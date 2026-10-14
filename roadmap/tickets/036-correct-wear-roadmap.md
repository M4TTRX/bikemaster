---
id: "036"
title: Correct WEAR_OS_ROADMAP.md
type: docs
priority: P1
status: done
area: docs
effort: S
audit_ref: [D3]
depends_on: ["006"]
assignee: matthieu.roux
---

# 036 — Correct WEAR_OS_ROADMAP.md

## Problem
`WEAR_OS_ROADMAP.md` contains several factual inaccuracies and misleading claims:
1. Claims heart rate streaming is throttled to 1Hz, but `WearCopilotManager` forwards raw events directly on every `onSensorChanged(SENSOR_DELAY_NORMAL)` without throttling.
2. Claims status is "Deployed Live", but the project has no automated release pipeline or Play Store track setup.
3. Describes auto-launch via full-screen intent as fully verified without documenting the 3-second relaunch notification loop (Ticket 006).
4. Mermaid diagram displays an invalid bidirectional edge `Repo -- ... --> WearReceiver`.

## Evidence
- [`WEAR_OS_ROADMAP.md#L9`](../../WEAR_OS_ROADMAP.md): "Status: Deployed Live"
- [`WEAR_OS_ROADMAP.md#L14`](../../WEAR_OS_ROADMAP.md): "streams over /velo/heart_rate at 1Hz"

## Proposed fix
1. Update status to reflect reality: "In active development / Local test builds verified on hardware".
2. Accurately describe optical HR sampling rates and any throttling behavior.
3. Fix the Mermaid diagram in section 2 to depict clear, accurate directional data flow.
4. Update the roadmap phase list with completed vs upcoming items.

## Acceptance criteria
- [x] `WEAR_OS_ROADMAP.md` accurately describes actual implemented behavior.
- [x] Mermaid syntax validated and rendering cleanly.

## Out of scope
Adding new Wear features.

## Resolution
- Corrected status to "In active development / Local test builds verified on hardware", removing inaccurate "Deployed Live" claim.
- Accurately documented optical PPG heart rate streaming: `Sensor.TYPE_HEART_RATE` with `SENSOR_DELAY_NORMAL` forwards raw events directly without software decimation (hardware sensor driver typically samples at ~1 Hz).
- Documented auto-launch decoupling and notification lifecycle per Ticket 006, eliminating the 3-second relaunch alert loop.
- Fixed the Mermaid architecture diagram: replaced invalid internal edges and confusing endpoint labels with clean directional flows across the Wearable Data Layer and within each module.
- Refreshed milestones (adding completed Phase 5 protocol & test verification) and organized upcoming quality/hardening backlog items.
