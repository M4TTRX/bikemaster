#!/usr/bin/env python3
"""Record a short Android emulator demo and export MP4, optimized GIF, and inspection PNGs."""

from __future__ import annotations

import argparse
import json
import math
import os
import struct
import subprocess
import sys
import time
from pathlib import Path
from typing import List, Optional, Tuple

import av
from PIL import Image

MAX_GIF_BYTES = 4 * 1024 * 1024  # 4 MB target for snappy GitHub PR rendering
DEVICE_TMP_MP4 = "/sdcard/velo_pr_demo.mp4"


def adb_cmd(serial: Optional[str], *args: str) -> List[str]:
    cmd = ["adb"]
    if serial:
        cmd.extend(["-s", serial])
    cmd.extend(args)
    return cmd


def try_emu_screenrecord(
    serial: Optional[str],
    mp4_path: Path,
    duration: int,
    target_fps: int,
) -> Optional[Tuple[List[Tuple[float, Image.Image]], str]]:
    """Attempt host-side `adb emu screenrecord` (best for headless emulators under GPU/CPU load)."""
    tmp_webm = mp4_path.with_suffix(".tmp_emu.webm")
    if tmp_webm.exists():
        tmp_webm.unlink()

    # Stop any leftover emulator recording cleanly before starting.
    subprocess.run(adb_cmd(serial, "emu", "screenrecord", "stop"), check=False, capture_output=True, timeout=5)

    try:
        start_proc = subprocess.run(
            adb_cmd(
                serial,
                "emu",
                "screenrecord",
                "start",
                "--bit-rate",
                "4000000",
                "--fps",
                str(max(12, min(30, target_fps * 2))),
                "--time-limit",
                str(duration + 10),
                str(tmp_webm),
            ),
            capture_output=True,
            text=True,
            timeout=10,
            check=False,
        )
        start_out = (start_proc.stdout or "") + (start_proc.stderr or "")
        if start_proc.returncode != 0 or "KO:" in start_out or "OK" not in start_out:
            return None

        time.sleep(max(1.0, float(duration)))
        subprocess.run(
            adb_cmd(serial, "emu", "screenrecord", "stop"),
            capture_output=True,
            timeout=10,
            check=False,
        )
        time.sleep(0.3)

        if not tmp_webm.exists() or tmp_webm.stat().st_size == 0:
            return None

        frames: List[Tuple[float, Image.Image]] = []
        with av.open(str(tmp_webm)) as container:
            if not container.streams.video:
                return None
            stream = container.streams.video[0]
            time_base = float(stream.time_base) if stream.time_base else 1.0 / 1000.0
            for idx, frame in enumerate(container.decode(video=0)):
                ts = (frame.pts * time_base) if frame.pts is not None else (idx / float(max(12, target_fps)))
                frames.append((float(ts), frame.to_image().convert("RGB")))

        if len(frames) < 5:
            return None

        t0 = frames[0][0]
        normalized = [(max(0.0, t - t0), img) for t, img in frames]
        encode_mp4_from_frames(normalized, mp4_path, target_fps=max(12, target_fps))
        return normalized, "emu_screenrecord"
    except Exception:
        return None
    finally:
        if tmp_webm.exists():
            tmp_webm.unlink()


def try_screenrecord(
    serial: Optional[str],
    mp4_path: Path,
    duration: int,
) -> Optional[Tuple[List[Tuple[float, Image.Image]], str]]:
    """Attempt native `adb shell screenrecord` and verify decodable frames via PyAV."""
    remote = DEVICE_TMP_MP4
    subprocess.run(adb_cmd(serial, "shell", "rm", "-f", remote), check=False, capture_output=True)

    try:
        proc = subprocess.run(
            adb_cmd(
                serial,
                "shell",
                "screenrecord",
                "--bit-rate",
                "4000000",
                "--time-limit",
                str(duration),
                remote,
            ),
            capture_output=True,
            timeout=duration + 15,
            check=False,
        )
    except subprocess.TimeoutExpired:
        return None

    if proc.returncode != 0:
        subprocess.run(adb_cmd(serial, "shell", "rm", "-f", remote), check=False, capture_output=True)
        return None

    pull = subprocess.run(
        adb_cmd(serial, "pull", remote, str(mp4_path)),
        capture_output=True,
        timeout=30,
        check=False,
    )
    subprocess.run(adb_cmd(serial, "shell", "rm", "-f", remote), check=False, capture_output=True)
    if pull.returncode != 0 or not mp4_path.exists() or mp4_path.stat().st_size == 0:
        return None

    frames: List[Tuple[float, Image.Image]] = []
    try:
        with av.open(str(mp4_path)) as container:
            if not container.streams.video:
                return None
            stream = container.streams.video[0]
            time_base = float(stream.time_base) if stream.time_base else 1.0 / 1000.0
            for idx, frame in enumerate(container.decode(video=0)):
                ts = (frame.pts * time_base) if frame.pts is not None else (idx / 30.0)
                frames.append((float(ts), frame.to_image().convert("RGB")))
    except Exception:
        return None

    if len(frames) < 5:
        return None

    # Normalize timestamps to start at 0.0
    t0 = frames[0][0]
    normalized = [(max(0.0, t - t0), img) for t, img in frames]
    return normalized, "screenrecord"


def decode_raw_screencap(raw: bytes) -> Optional[Image.Image]:
    """Decode Android raw `screencap` framebuffer supporting 12-byte (3x uint32) and 16-byte (4x uint32) headers."""
    if len(raw) < 16:
        return None

    for header_size in (16, 12):
        w, h, fmt = struct.unpack_from("<III", raw, 0)
        if w <= 0 or h <= 0 or w > 8192 or h > 8192:
            continue
        expected = w * h * 4
        payload = raw[header_size:]
        if len(payload) == expected:
            # Format 1 = RGBA_8888, 2 = RGBX_8888, 5 = BGRA_8888
            if fmt == 5:
                img = Image.frombytes("RGBA", (w, h), payload, "raw", "BGRA")
            else:
                img = Image.frombytes("RGBA", (w, h), payload, "raw", "RGBA")
            return img.convert("RGB")
    return None


def capture_screencap_frame(serial: Optional[str], use_png_only: bool) -> Tuple[Optional[Image.Image], bool]:
    """Capture one frame using raw screencap (fast) with PNG fallback."""
    if not use_png_only:
        try:
            res = subprocess.run(
                adb_cmd(serial, "exec-out", "screencap"),
                capture_output=True,
                timeout=10,
                check=False,
            )
            if res.returncode == 0 and res.stdout:
                img = decode_raw_screencap(res.stdout)
                if img is not None:
                    return img, False
        except subprocess.TimeoutExpired:
            pass

    try:
        res_png = subprocess.run(
            adb_cmd(serial, "exec-out", "screencap", "-p"),
            capture_output=True,
            timeout=15,
            check=False,
        )
    except subprocess.TimeoutExpired:
        return None, True

    if res_png.returncode == 0 and res_png.stdout:
        from io import BytesIO

        try:
            img = Image.open(BytesIO(res_png.stdout)).convert("RGB")
            return img, True
        except Exception:
            return None, True
    return None, use_png_only


def capture_screencap_burst(
    serial: Optional[str],
    duration: int,
) -> Tuple[List[Tuple[float, Image.Image]], str]:
    """Capture continuous burst of frames via adb exec-out screencap with wall-clock timestamps."""
    frames: List[Tuple[float, Image.Image]] = []
    use_png_only = False
    used_png_at_all = False
    start = time.monotonic()

    while True:
        elapsed = time.monotonic() - start
        if elapsed >= duration and len(frames) >= 5:
            break
        if elapsed >= duration + 5:
            break
        img, png_used = capture_screencap_frame(serial, use_png_only)
        if png_used:
            use_png_only = True
            used_png_at_all = True
        if img is not None:
            frames.append((time.monotonic() - start, img))

    method = "screencap_png" if used_png_at_all else "screencap_raw"
    return frames, method


def resample_frames_for_video(
    frames: List[Tuple[float, Image.Image]],
    target_fps: int,
) -> Tuple[List[Image.Image], int]:
    """Resample timestamped frames to constant FPS for smooth real-time playback."""
    if not frames:
        return [], target_fps
    total_duration = max(1.0, frames[-1][0])
    fps = max(1, target_fps)
    total_steps = max(2, int(round(total_duration * fps)))
    out: List[Image.Image] = []
    src_idx = 0
    for step in range(total_steps):
        t = step / float(fps)
        while src_idx + 1 < len(frames) and frames[src_idx + 1][0] <= t:
            src_idx += 1
        out.append(frames[src_idx][1])
    return out, fps


def encode_mp4_from_frames(
    frames: List[Tuple[float, Image.Image]],
    mp4_path: Path,
    target_fps: int = 12,
    max_width: int = 720,
) -> None:
    """Encode timestamped PIL frames into an MP4 video using PyAV (libx264 then mpeg4)."""
    if not frames:
        raise RuntimeError("No frames captured to encode MP4")

    resampled, fps = resample_frames_for_video(frames, target_fps)
    src_w, src_h = resampled[0].size
    scale = min(1.0, max_width / float(src_w)) if max_width > 0 else 1.0
    out_w = max(2, int(round(src_w * scale)) // 2 * 2)
    out_h = max(2, int(round(src_h * scale)) // 2 * 2)

    resized_cache: dict[int, Image.Image] = {}

    def get_resized(img: Image.Image) -> Image.Image:
        key = id(img)
        if key not in resized_cache:
            if (img.width, img.height) != (out_w, out_h):
                resized_cache[key] = img.resize((out_w, out_h), Image.Resampling.LANCZOS)
            else:
                resized_cache[key] = img
        return resized_cache[key]

    last_err: Optional[Exception] = None
    for codec_name in ("libx264", "mpeg4"):
        try:
            with av.open(str(mp4_path), mode="w") as container:
                stream = container.add_stream(codec_name, rate=fps)
                stream.width = out_w
                stream.height = out_h
                stream.pix_fmt = "yuv420p"
                if codec_name == "libx264":
                    stream.options = {"preset": "medium", "crf": "23"}

                for img in resampled:
                    frame = av.VideoFrame.from_image(get_resized(img))
                    for packet in stream.encode(frame):
                        container.mux(packet)

                for packet in stream.encode():
                    container.mux(packet)
            return
        except Exception as exc:
            last_err = exc
            if mp4_path.exists():
                mp4_path.unlink()

    raise RuntimeError(f"Failed to encode MP4 with libx264/mpeg4: {last_err}")


def build_gif_from_frames(
    frames: List[Tuple[float, Image.Image]],
    gif_path: Path,
    gif_width: int,
    target_fps: int,
) -> int:
    """Create a crisp looping GIF <= 4 MB preserving real-time frame durations."""
    if not frames:
        raise RuntimeError("No frames available to build GIF")

    # Subsample source frames so adjacent timestamps are at least 1/target_fps apart
    min_dt = 1.0 / max(1, target_fps)
    selected: List[Tuple[float, Image.Image]] = [frames[0]]
    for t, img in frames[1:]:
        if (t - selected[-1][0]) >= min_dt * 0.85:
            selected.append((t, img))

    if len(selected) < 2 and len(frames) >= 2:
        selected = frames

    # Compute per-frame durations in ms (GIF delays are quantized to 10ms)
    durations_ms: List[int] = []
    for idx, (t, _) in enumerate(selected):
        if idx + 1 < len(selected):
            dt = selected[idx + 1][0] - t
        elif idx > 0:
            dt = t - selected[idx - 1][0]
        else:
            dt = min_dt
        delay = int(round(max(40.0, min(1500.0, dt * 1000.0)) / 10.0) * 10)
        durations_ms.append(delay)

    attempts = [
        (gif_width, 256, 1),
        (gif_width, 128, 1),
        (max(240, int(gif_width * 0.8)), 128, 1),
        (max(220, int(gif_width * 0.7)), 64, 2),
    ]

    for width, colors, stride in attempts:
        subset = selected[::stride]
        subset_durations = [
            sum(durations_ms[i : i + stride]) for i in range(0, len(selected), stride)
        ]
        src_w, src_h = subset[0][1].size
        out_w = min(width, src_w)
        out_h = max(2, int(round(src_h * (out_w / float(src_w)))))

        palette_frames: List[Image.Image] = []
        for _, img in subset:
            resized = img.resize((out_w, out_h), Image.Resampling.LANCZOS)
            quantized = resized.quantize(colors=colors, method=Image.Quantize.MEDIANCUT)
            palette_frames.append(quantized)

        palette_frames[0].save(
            str(gif_path),
            save_all=True,
            append_images=palette_frames[1:],
            duration=subset_durations,
            loop=0,
            optimize=True,
            disposal=2,
        )
        size_bytes = gif_path.stat().st_size
        if size_bytes <= MAX_GIF_BYTES:
            return size_bytes

    return gif_path.stat().st_size


def export_inspection_frames(
    frames: List[Tuple[float, Image.Image]],
    frames_dir: Path,
    count: int = 6,
) -> List[str]:
    """Export evenly spaced inspection PNGs for agent visual verification."""
    frames_dir.mkdir(parents=True, exist_ok=True)
    for existing in frames_dir.glob("*.png"):
        existing.unlink()

    if not frames:
        return []

    total = len(frames)
    if total <= count:
        indices = list(range(total))
    else:
        indices = sorted({min(total - 1, int(round(i * (total - 1) / float(count - 1)))) for i in range(count)})

    exported: List[str] = []
    for out_idx, src_idx in enumerate(indices, start=1):
        out_path = frames_dir / f"frame_{out_idx:02d}.png"
        frames[src_idx][1].save(str(out_path), format="PNG", optimize=True)
        exported.append(str(out_path))
    return exported


def main() -> int:
    parser = argparse.ArgumentParser(description="Record Android emulator demo for PR visual diff.")
    parser.add_argument("--output-dir", required=True, help="Directory for output MP4, GIF, and frames.")
    parser.add_argument("--name", required=True, help="Base name (e.g., before or after).")
    parser.add_argument("--duration", type=int, default=7, help="Recording duration in seconds (default: 7).")
    parser.add_argument("--gif-width", type=int, default=360, help="Target GIF width in px (default: 360).")
    parser.add_argument("--fps", type=int, default=12, help="Target GIF FPS (default: 12).")
    parser.add_argument("--serial", default=None, help="Optional ADB device serial.")
    args = parser.parse_args()

    out_dir = Path(args.output_dir).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    mp4_path = out_dir / f"{args.name}.mp4"
    gif_path = out_dir / f"{args.name}.gif"
    frames_dir = out_dir / f"{args.name}_frames"

    result = try_emu_screenrecord(args.serial, mp4_path, args.duration, args.fps)
    if result is None:
        result = try_screenrecord(args.serial, mp4_path, args.duration)
    if result is not None:
        frames, method = result
    else:
        frames, method = capture_screencap_burst(args.serial, args.duration)
        if not frames:
            print(json.dumps({"error": "Failed to capture any frames from emulator"}), file=sys.stderr)
            return 1
        encode_mp4_from_frames(frames, mp4_path, target_fps=max(8, args.fps))

    gif_bytes = build_gif_from_frames(frames, gif_path, args.gif_width, args.fps)
    inspection_frames = export_inspection_frames(frames, frames_dir, count=6)

    total_span = max(0.01, frames[-1][0] - frames[0][0]) if len(frames) > 1 else float(args.duration)
    actual_fps = round(len(frames) / total_span, 2)

    summary = {
        "method": method,
        "frame_count": len(frames),
        "duration_seconds": round(total_span, 2),
        "actual_fps": actual_fps,
        "mp4_path": str(mp4_path),
        "mp4_size_kb": round(mp4_path.stat().st_size / 1024.0, 1),
        "gif_path": str(gif_path),
        "gif_size_kb": round(gif_bytes / 1024.0, 1),
        "inspection_frames": inspection_frames,
    }
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
