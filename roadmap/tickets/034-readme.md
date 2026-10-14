---
id: "034"
title: Add project README.md
type: docs
priority: P1
status: done
area: docs
effort: S
audit_ref: [D1]
depends_on: []
assignee:
---

# 034 — Add project README.md

## Problem
The root of the repository lacks a `README.md`. There is no introduction to what Velo is, what prerequisites are needed to build it, how to run tests, how the emulator mock simulator works, or what architecture it follows.

## Evidence
- `ls README.md` -> file not found.

## Proposed fix
Create a comprehensive `README.md` containing:
1. **Project Overview**: Modern Android & Wear OS bike computer designed for true pitch-black OLED screens.
2. **Key Capabilities**: Bluetooth LE sensors (CSC speed/cadence, HR, Power meters), Wear OS wrist PPG companion, FusedLocation GPS, zero-power OLED styling.
3. **Module Structure**: Overview of `:app` (phone) and `:wear` (smartwatch companion).
4. **Development Prerequisites**: JDK 17, Android SDK 35, Gradle setup.
5. **Building & Running**: Gradle command examples for compiling, running unit tests, and linting.
6. **Mock Simulator Guide**: How to test telemetry and sensor dynamics on Android emulator without hardware.

## Acceptance criteria
- [x] Root `README.md` created and formatted with GitHub Flavored Markdown.
- [x] Build and test commands documented accurately.

## Out of scope
Detailed protocol specification (covered in Ticket 035).

## Resolution
- Created root `README.md` formatted with GitHub Flavored Markdown documenting:
  - Velo project overview, architecture, and pitch-black OLED display design principles.
  - Key capabilities: BLE sensor connectivity (CSC, HRM, CPS), Wear OS wrist PPG companion integration, FusedLocation GPS with noise filtering, and foreground service recording.
  - Multi-module structure (`:app`, `:wear`, config, roadmap) and shared `applicationId`.
  - Development prerequisites (JDK 17 via Gradle toolchain, Android SDK 35).
  - Accurate Gradle commands for compilation (`assembleDebug`), unit testing (`testDebugUnitTest`), static analysis (`detekt`), Android lint (`lintDebug`), and all checks (`check`).
  - Comprehensive Mock Simulator guide explaining synthetic telemetry dynamics and how to enable the simulator in the Android Emulator via Settings.
