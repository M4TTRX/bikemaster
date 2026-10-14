---
id: "025"
title: Unit tests for parsing, persistence and accumulation
type: test
priority: P1
status: done
area: app, wear
effort: M
audit_ref: [H8, A2]
depends_on: ["004", "005"]
assignee:
---

# 025 — Unit tests for parsing, persistence and accumulation

## Problem
The existing test suite (`BlePairingTest.kt`, `RideStateTest.kt`, `RideTelemetryTest.kt`, `WatchRideStatusTest.kt`) primarily asserts enum entries counts and trivial data-class properties. There is **zero test coverage** for the code paths that have the highest mathematical and hardware failure risk:
- Bluetooth GATT byte parsing (CSC speed/cadence unpacking, 16-bit crank rollover, 32-bit wheel rollover, HRM 8-bit vs 16-bit flags, Power watts/crank offset parsing).
- `RideAccumulator` distance, average speed, and average power calculations (B1 and B2 bugs would have been caught).
- Settings storage serialization and deserialization.

## Evidence
- [`app/src/test/java/com/velo/app/model/BlePairingTest.kt`](../../app/src/test/java/com/velo/app/model/BlePairingTest.kt): Asserts enum sizes and titles.
- Zero tests in `app/src/test` covering `SingleSensorBleManager` byte packet handlers.

## Proposed fix
1. Create `CscMeasurementParserTest`:
   - Test wheel revolution rollover across 32-bit boundary (`0xFFFFFFFF` -> `0x00000005`).
   - Test crank revolution rollover across 16-bit boundary (`0xFFFF` -> `0x000A`).
   - Test 1024Hz fractional time rollover.
2. Create `HrmMeasurementParserTest`:
   - Test 8-bit format (flag bit 0 = 0).
   - Test 16-bit format (flag bit 0 = 1).
3. Create `CyclingPowerMeasurementParserTest`:
   - Test instantaneous power (W) unpacking.
   - Test crank revolution parsing when bit 5 is enabled with variable optional offsets.
4. Create `RideAccumulatorTest` (testing the accumulator introduced in Tickets 004/005).

## Acceptance criteria
- [x] Comprehensive unit tests for all GATT parser edge cases.
- [x] Rollover arithmetic validated for 16-bit and 32-bit counters.
- [x] Tests run fast and completely offline with standard JUnit 4/5.

## Out of scope
Robolectric / instrumented on-device tests.

## Resolution
- Extracted pure, offline-testable BLE GATT parsers conforming to Bluetooth SIG specifications:
  - `CscMeasurementParser` (0x2A5B): handles wheel revs (uint32) 32-bit rollover, crank revs (uint16) 16-bit rollover, and 1024Hz fractional event time (uint16) rollover.
  - `HrmMeasurementParser` (0x2A37): handles 8-bit vs 16-bit format flags, sensor contact status, energy expended, and RR intervals.
  - `CyclingPowerMeasurementParser` (0x2A63): handles instantaneous power (sint16 clamped >= 0), and crank revolution/time unpacking with variable optional offsets (balance +1, torque +2, wheel +6).
- Updated `SingleSensorBleManager` to delegate packet parsing and rollover state tracking to the parser classes.
- Added comprehensive unit tests in JUnit 4:
  - `CscMeasurementParserTest`: validates 32-bit wheel rollover (`0xFFFFFFFF` -> `0x00000005` = 6 revs), 16-bit crank rollover (`0xFFFF` -> `0x000A` = 11 revs), 1024Hz time rollover, truncated packets, and zero-delta bounds.
  - `HrmMeasurementParserTest`: validates 8-bit vs 16-bit HR formats, max byte (255), >255 values (300), truncated packets, contact flags, energy expended, and RR-intervals.
  - `CyclingPowerMeasurementParserTest`: validates instantaneous power, negative power clamping, bit 5 crank offsets across all flag combinations, 16-bit crank and time rollover, and truncation resilience.
  - `SettingsRepositoryTest`: validates settings persistence, corrupt preference fallbacks, and cockpit tile/source serialization/deserialization (complementing existing `PairedBleDeviceStorageTest` and `RideAccumulatorTest`).
