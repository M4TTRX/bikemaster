# GPX Route Navigation

## Sub-features

- `RouteSourceSheet` modal with GPX file import, Komoot URL load, and built-in sample route
- `GpxRoutePreviewScreen` confirm/cancel flow
- Split-screen MapLibre canvas (`VeloMapLibreCanvas`) with breadcrumb polyline and dynamic Row 1 climb HUD

## How to get to it (user POV)

From the `IDLE` dashboard, tap `Load GPX`. Select the sample alpine route card (`content-desc="Sample Route"`), then confirm on the route preview sheet.

## Driving it with adb + UIAutomator

Run `python3 .agents/skills/verify/scripts/verify_velo.py --drive route --evidence-dir /tmp/velo-verify`.
The script taps `text="Load GPX"`, verifies `RouteSourceSheet` renders, taps `content-desc="Sample Route"`, and captures `route_sheet.png` and `route_active.png`.

## Gotchas

- `VeloMapLibreCanvas` uses native OpenGL surfaces; verify it on a real device or GPU-accelerated emulator (`-gpu host` or `swiftshader_indirect`), never in JVM Roborazzi tests.
- Map vector tiles require network connectivity on first load; without network, the OLED route polyline still renders over the `#000000` canvas.
