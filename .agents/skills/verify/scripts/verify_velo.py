#!/usr/bin/env python3
"""Deterministic adb + UIAutomator verification driver for Velo."""

from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.velo.app"
ACTIVITY = "com.velo.app/.MainActivity"
PERMISSIONS = [
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.BLUETOOTH_SCAN",
    "android.permission.BLUETOOTH_CONNECT",
]


def adb_path() -> str:
    sdk = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Library/Android/sdk")
    candidate = Path(sdk) / "platform-tools" / "adb"
    return str(candidate) if candidate.exists() else "adb"


def run_adb(args: list[str], serial: str | None = None, check: bool = True) -> subprocess.CompletedProcess[bytes]:
    cmd = [adb_path()]
    if serial:
        cmd.extend(["-s", serial])
    cmd.extend(args)
    try:
        return subprocess.run(cmd, check=check, capture_output=True)
    except subprocess.CalledProcessError as exc:
        stderr = exc.stderr.decode("utf-8", errors="replace").strip()
        stdout = exc.stdout.decode("utf-8", errors="replace").strip()
        detail = stderr or stdout or f"exit status {exc.returncode}"
        raise RuntimeError(f"adb command failed ({' '.join(cmd)}): {detail}") from exc


def doctor(serial: str | None) -> int:
    devices_out = run_adb(["devices"], check=True).stdout.decode("utf-8", errors="replace")
    online = [
        line.split("\t")[0]
        for line in devices_out.splitlines()[1:]
        if line.strip() and "\tdevice" in line
    ]
    if not online:
        print("DOCTOR FAIL: no online adb device/emulator found.", file=sys.stderr)
        return 1

    target = serial or online[0]
    boot = run_adb(["shell", "getprop", "sys.boot_completed"], serial=target).stdout.decode().strip()
    pkg = run_adb(["shell", "pm", "path", PACKAGE], serial=target, check=False).stdout.decode().strip()
    if boot != "1":
        print(f"DOCTOR FAIL: device {target} sys.boot_completed={boot!r}", file=sys.stderr)
        return 1
    if not pkg:
        print(f"DOCTOR FAIL: package {PACKAGE} is not installed on {target}", file=sys.stderr)
        return 1
    print(f"DOCTOR OK: target={target}, boot=1, package={pkg}")
    return 0


def screencap(output_path: Path, serial: str | None) -> None:
    res = run_adb(["exec-out", "screencap", "-p"], serial=serial)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_bytes(res.stdout)
    print(f"Saved screenshot: {output_path} ({len(res.stdout)} bytes)")


UI_DUMP_DEVICE_PATH = "/data/local/tmp/velo_ui_dump.xml"


def dump_ui(output_path: Path, serial: str | None) -> ET.Element:
    run_adb(["shell", "uiautomator", "dump", UI_DUMP_DEVICE_PATH], serial=serial)
    xml_bytes = run_adb(["exec-out", "cat", UI_DUMP_DEVICE_PATH], serial=serial).stdout
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_bytes(xml_bytes)
    text = xml_bytes.decode("utf-8", errors="replace").strip()
    if "<hierarchy" not in text:
        raise RuntimeError(f"uiautomator dump did not return XML hierarchy: {text[:200]}")
    return ET.fromstring(text[text.index("<hierarchy") :])


def tap_node(root: ET.Element, *, text: str | None = None, content_desc: str | None = None, serial: str | None = None) -> bool:
    for node in root.iter("node"):
        if text is not None and node.attrib.get("text") != text:
            continue
        if content_desc is not None and node.attrib.get("content-desc") != content_desc:
            continue
        bounds = node.attrib.get("bounds", "")
        match = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if not match:
            continue
        x1, y1, x2, y2 = map(int, match.groups())
        cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
        run_adb(["shell", "input", "tap", str(cx), str(cy)], serial=serial)
        return True
    return False


def launch(apk_path: Path, serial: str | None, evidence_dir: Path) -> int:
    if apk_path.exists():
        run_adb(["install", "-r", str(apk_path)], serial=serial)
    for perm in PERMISSIONS:
        run_adb(["shell", "pm", "grant", PACKAGE, perm], serial=serial, check=False)
    run_adb(["shell", "am", "force-stop", PACKAGE], serial=serial, check=False)
    run_adb(["shell", "am", "start", "-n", ACTIVITY], serial=serial)
    time.sleep(2.0)
    root = dump_ui(evidence_dir / "ui_dump_launch.xml", serial)
    screencap(evidence_dir / "launch.png", serial)
    pid = run_adb(["shell", "pidof", PACKAGE], serial=serial, check=False).stdout.decode().strip()
    if not pid:
        print("LAUNCH FAIL: app process did not start", file=sys.stderr)
        return 1
    has_start = any(n.attrib.get("text") == "START RIDE" for n in root.iter("node"))
    print(f"LAUNCH OK: pid={pid}, start_button_visible={has_start}")
    if not has_start:
        print("LAUNCH FAIL: START RIDE control not visible on initial screen", file=sys.stderr)
        return 1
    return 0


def drive(journey: str, serial: str | None, evidence_dir: Path) -> int:
    if journey == "cockpit":
        root = dump_ui(evidence_dir / "ui_dump_idle.xml", serial)
        screencap(evidence_dir / "idle.png", serial)
        if not tap_node(root, text="START RIDE", serial=serial):
            print("DRIVE FAIL: START RIDE node not found", file=sys.stderr)
            return 1
        time.sleep(2.0)
        root = dump_ui(evidence_dir / "ui_dump_recording.xml", serial)
        screencap(evidence_dir / "recording.png", serial)
        if not tap_node(root, text="PAUSE", serial=serial):
            print("DRIVE FAIL: PAUSE node not found", file=sys.stderr)
            return 1
        time.sleep(1.0)
        root = dump_ui(evidence_dir / "ui_dump_paused.xml", serial)
        screencap(evidence_dir / "paused.png", serial)
        if not tap_node(root, text="Finish", serial=serial):
            print("DRIVE FAIL: Finish node not found", file=sys.stderr)
            return 1
        time.sleep(1.0)
        finished_root = dump_ui(evidence_dir / "ui_dump_finished.xml", serial)
        screencap(evidence_dir / "finished.png", serial)
        has_summary = any(n.attrib.get("text") in ("Congrats!", "New Trip") for n in finished_root.iter("node"))
        if not has_summary:
            print("DRIVE FAIL: expected finished ride summary ('Congrats!' / 'New Trip') not found", file=sys.stderr)
            return 1
        print(f"DRIVE OK: cockpit journey evidence saved in {evidence_dir}")
        return 0

    if journey == "route":
        root = dump_ui(evidence_dir / "ui_dump_route_idle.xml", serial)
        if not tap_node(root, text="Load GPX", serial=serial):
            print("DRIVE FAIL: Load GPX node not found", file=sys.stderr)
            return 1
        time.sleep(1.0)
        root = dump_ui(evidence_dir / "ui_dump_route_sheet.xml", serial)
        screencap(evidence_dir / "route_sheet.png", serial)
        if not tap_node(root, content_desc="Sample Route", serial=serial):
            print("DRIVE FAIL: Sample Route node not found", file=sys.stderr)
            return 1
        time.sleep(1.5)
        dump_ui(evidence_dir / "ui_dump_route_preview.xml", serial)
        screencap(evidence_dir / "route_preview.png", serial)
        print(f"DRIVE OK: route journey evidence saved in {evidence_dir}")
        return 0

    print(f"Unknown journey: {journey}", file=sys.stderr)
    return 2


def cleanup(serial: str | None, evidence_dir: Path) -> int:
    run_adb(["shell", "am", "force-stop", PACKAGE], serial=serial, check=False)
    run_adb(["shell", "rm", "-f", UI_DUMP_DEVICE_PATH], serial=serial, check=False)
    print(f"CLEANUP OK: stopped {PACKAGE}; evidence preserved at {evidence_dir}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify Velo APK via adb + UIAutomator.")
    parser.add_argument("--serial", help="Optional adb device serial")
    parser.add_argument("--evidence-dir", default="/tmp/velo-verify", help="Directory for proof artifacts")
    parser.add_argument("--apk", default="app/build/outputs/apk/debug/app-debug.apk", help="Debug APK path")
    parser.add_argument("--doctor", action="store_true", help="Check adb target and package readiness")
    parser.add_argument("--launch", action="store_true", help="Install/grant/launch app and capture initial UI")
    parser.add_argument("--drive", choices=["cockpit", "route"], help="Run a mapped verification journey")
    parser.add_argument("--screencap", help="Capture a single screenshot to this filename inside evidence-dir")
    parser.add_argument("--cleanup", action="store_true", help="Stop app instance while preserving evidence")
    args = parser.parse_args()

    evidence_dir = Path(args.evidence_dir)
    try:
        if args.doctor:
            return doctor(args.serial)
        if args.launch:
            return launch(Path(args.apk), args.serial, evidence_dir)
        if args.drive:
            return drive(args.drive, args.serial, evidence_dir)
        if args.screencap:
            screencap(evidence_dir / args.screencap, args.serial)
            return 0
        if args.cleanup:
            return cleanup(args.serial, evidence_dir)
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1
    parser.print_help()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
