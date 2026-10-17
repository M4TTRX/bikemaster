---
id: "052"
title: "Overhaul OLED MapLibre style for higher contrast and city, park, and street name labels"
status: done
priority: high
depends_on: ["050"]
---

# 052 — High-Contrast OLED Map Style with City, Park & Street Labels

## Objective
Fix missing map labels and overly dark/low-contrast cartography in `app/src/main/assets/map_style_oled.json`:
1. **Root Cause of Missing Labels**: OpenFreeMap (`https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf`) only serves `["Noto Sans Regular"]`, `["Noto Sans Bold"]`, and `["Noto Sans Italic"]`. Every `symbol` layer MUST explicitly declare `"text-font": ["Noto Sans Regular"]` or `["Noto Sans Bold"]` inside `"layout"`.
2. **Add Missing Geographic & Street Labels**:
   - **Parks & Nature Reserves (`park-label`)**: `source-layer: "park"` (and/or `"poi"` / `"mountain_peak"`), showing park names in soft sage/mint (`#7FA896`) with `#000000` halo.
   - **Street & Road Names (`road-label`)**: `source-layer: "transportation_name"`, `"text-field": ["coalesce", ["get", "name:latin"], ["get", "name"]]`, `"symbol-placement": "line"`, `"text-font": ["Noto Sans Regular"]`, `#94A3B8` fill with `#000000` halo (`text-halo-width: 2`).
   - **Villages, Hamlets & Suburbs (`place-village-suburb`)**: `source-layer: "place"`, filter `["in", "class", "village", "hamlet", "suburb", "quarter", "neighbourhood"]`, `"text-font": ["Noto Sans Regular"]`, `#CBD5E1` fill with `#000000` halo (`text-halo-width: 2`).
   - **Cities & Towns (`place-city-town`)**: `source-layer: "place"`, filter `["in", "class", "city", "town"]`, `"text-font": ["Noto Sans Bold"]`, interpolated text-size `12` to `18`, `#F1F5F9` high-contrast fill with `#000000` halo (`text-halo-width: 2.5`).
3. **Increase Map Contrast (Less Dark, Clearly Legible Outdoors)**:
   - Keep `"background"` pure OLED black `#000000`.
   - Boost `"park"` fill from `#081B12` to `#0F291E` (`fill-opacity: 0.75`) and add `"landcover"`/`"landuse"` forest/wood/grass layer (`#0C2218`, `fill-opacity: 0.55`).
   - Boost `"water"` fill from `#050D14` to `#0E2439` and add `"waterway"` lines (`#14324F`).
   - Boost `"building"` fill from `#0D0F12` to `#161A22` (`fill-opacity: 0.75`).
   - Boost `"roads-minor"` from `#181C23` to `#2C3442`.
   - Add `"roads-secondary-tertiary"` (`class` in `secondary`, `tertiary`) in `#3D4758`.
   - Boost `"roads-major"` (`class` in `motorway`, `trunk`, `primary`) from `#2A303C` to `#526077`.
   - Change `"cycleways-paths"` from green/teal `#14B8A6` to slate-blue `#38BDF8` (`line-opacity: 0.55`, dashed `[2, 2]`) so no green/teal remains on the base map.

## Exact File Changes
1. Update `app/src/main/assets/map_style_oled.json` with the higher-contrast layers and explicit `Noto Sans Regular` / `Noto Sans Bold` symbol layers for parks, streets, villages/suburbs, and cities/towns.
2. Update `testMapStyleOledJsonIsValidAndContainsRequiredLayers` in `app/src/test/java/com/velo/app/ui/map/GpxGeoJsonBuilderTest.kt` to assert:
   - Pure black `#000000` background
   - Higher-contrast water `#0E2439`, park `#0F291E`, minor roads `#2C3442`, major roads `#526077`
   - Explicit `"Noto Sans Regular"` and `"Noto Sans Bold"` font stacks
   - Presence of `"place-city-town"`, `"place-village-suburb"`, `"park-label"`, and `"road-label"` layers.

## Acceptance Criteria & Verification
- `map_style_oled.json` is valid JSON and contains all required road, water, park, building, and symbol layers with `Noto Sans` fonts.
- `./gradlew :app:testDebugUnitTest :app:detekt` passes cleanly.
