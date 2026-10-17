# GPX Navigation — Agent Learnings & Course-Correction Log

This living document tracks architectural assumptions, discoveries, library quirks, and steering adjustments across the GPX Map & Breadcrumb Navigation tickets (`041`–`050`).

> [!IMPORTANT]
> **Mandatory Rule for Implementer Agents**:
> 1. **Before starting any ticket (`041`–`050`)**: Read this entire file so you inherit any API discoveries or course corrections from earlier tickets.
> 2. **Before marking your ticket `done`**: Add a concise entry under **Section 2 (Ticket Implementation Learnings)** and update **Section 3 (Downstream Steering Notes)** if anything you discovered affects subsequent tickets.

---

## 1. Baseline Decisions & Invariants

- **Visual Reference Mock**: [`docs/mocks/gpx-navigation-hud.html`](../docs/mocks/gpx-navigation-hud.html)
- **Architecture Blueprint**: [`docs/gpx-navigation-architecture.md`](../docs/gpx-navigation-architecture.md)
- **Color Rule**: All numeric metric digits are **pure white (`#FFFFFF`)** using `Roboto Flex (width = 65f, weight = 700)`. Only Heart Rate uses physiological zone colors via the 4-bar capsule system (`HeartRateZoneCapsules.kt`).
- **Hero Speed Font**: `Barlow Condensed Italic` (`700` weight) in pure white (`#FFFFFF`).
- **Dynamic Row 1 Fallback**: When no hills remain ahead on the active route (or on a flat GPX), the top-right slot of Row 1 displays **`TIME IN ZONE`** (duration spent in the active heart rate zone).
- **Edge-to-Edge Bars**: Top Android status bar and bottom gesture navigation bar must remain visible with white icons/handle against the `#000000` canvas and top map vignette.

---

### Ticket 041 — GPX domain models, streaming XML parser, and elevation-aware ETA
- **Status**: done
- **Key Decisions / Findings**:
  - Implemented `GpxParser` using Java / Android standard `SAXParserFactory` (`org.xml.sax.helpers.DefaultHandler`). Unlike `XmlPullParserFactory` which returns `null` in unmocked local JVM unit tests when `unitTests.isReturnDefaultValues = true`, standard SAX is available in both Android SDK runtime (API 1+) and the standard JDK, executing fast streaming XML parsing without extra dependencies or Robolectric.
  - Implemented 50m horizontal rolling average elevation smoothing over coordinate distance arrays, calculating smoothed grade percent per point and total smoothed elevation gain.
  - ETA calculation precisely matches formula $\text{ETA} = \frac{\text{dist}}{6.9444} + (\text{gain} \times 6.0)$.
- **Deviations from Blueprint (if any)**:
  - Switched from `XmlPullParser` to `SAXParserFactory` so parser runs cleanly in both Gradle JVM unit tests and Android device runtime.
- **Impact on Downstream Tickets**:
  - Downstream tickets (042 Climb Detector, 043 Route Repository, 044 Breadcrumb Navigation) can consume `GpxParser.parse(inputStream)` and `GpxRoute` directly with guaranteed valid cumulative distances and smoothed grades.

---

## 3. Downstream Steering Notes (Active Adjustments)

- Ticket 042 (Climb Detector) will consume `GpxRoute.points` (`GpxTrackPoint`) where `cumulativeDistanceMeters` and `elevationMeters` are pre-smoothed.
