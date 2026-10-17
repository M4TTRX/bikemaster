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

## 2. Ticket Implementation Learnings

<!-- Implementer agents: append a subsection for your ticket below as you complete it! -->

### Template for New Entries
```markdown
### Ticket 04X — <Title>
- **Status**: done
- **Key Decisions / Findings**:
  - ...
- **Deviations from Blueprint (if any)**:
  - ...
- **Impact on Downstream Tickets**:
  - ...
```

---

## 3. Downstream Steering Notes (Active Adjustments)

- *None yet — Ticket `041` is ready to start.*
