# Milestone 9a: tiers, areas by containment, dependencies only to the coarser level

State: done (base extension 0.9.0). Design: `docs/terrain-redesign.md` (sections 3 and 10). This file is the English record of what was built.

## Tiers
A feature type may name a **tier**, its level in the hierarchy of the world (`FeatureType.Builder.tier(int)`, constants in `Tiers`): 1 continent, 2 landform, 3 detail, 4 settlement, 5 network. 0 (default) means none. The tier gives the rough order of generation; the real order stays dynamic (parents, dependencies, priority). The shaping order (priority) is not changed.

- **Generator phases follow from the tier:** `Tiers.phaseOf(tier)` is the tier minus one. Continents are phase 0, details (hills, lakes) phase 2, settlements (villages) phase 3. Phase 1 is free for the landforms of 9b; a phase without generators costs nothing. The reference checksums did not change: the order of the generators is the same.
- Types of `base`: `continent` 1; `hill`, `lake`, `spring`, `river` 3; `village`, `market`, `smith` 4; `road` 5.

## Dependencies only to the coarser level
Registry check at startup (`RegistryException`, so a mistake of an extension shows at start, not in a world):
- A type may **need** (`NeedSpec`) only a type of the **same or a coarser level** (a tier number that is not greater). The smith needs the market (both tier 4). A hill (3) could not need a village (4).
- A type that **attaches** to a parent (`attachesTo`) must not be coarser than that parent. A parent never depends on its subtree: it does not disappear because a child could not be placed.
- Types without a tier are exempt, so existing extensions keep working.

## Areas by containment
A feature without a parent of its own is assigned to the **area that contains it** (`ResolvedFeature.area()`, an ID).
- Who gets one: top-level **point** features of a type with a tier. Lines (rivers, roads) cross areas and get none; parts (market, smith) have their parent.
- Candidates: top-level polygon features of a type with a **coarser** tier (a continent for a village, a landform for a village or a hill). The anchor must lie inside the polygon (`GeometryMath.contains`).
- The most specific one wins: the highest tier, then the smallest bounds, then the ID. In the ocean there is none and the feature stays without a parent.
- **Removed with its area:** the area is resolved first. If it does not exist, a generated feature is not generated (`resolve.not_generated` with the reason `resolve.area_not_generated`), a hand-placed one stays with the warning `resolve.not_met`, as for any failed condition. Continents always exist today (no conditions), so this only shows with the landforms of 9b.
- The document is not changed: assignment is part of the resolution and stored in `resolved.bin` (an optional trailing field of each feature record, so files written before are still read). Moving an area in an editor will have to take its features into account (later).

## Not part of this milestone
Showing the area on the map and in the overlay (the data is there), the landform types and the landform field (9b), the site check and the seam test (9c), level by level generation (11).

## Tests
`TierTest` (core, without `base`): most specific area, parts keep their parent, types without a tier get none, removal with the area (generated and hand-placed), storage in the resolution file, thread count, refusal of a need on a finer level and of a part above its parent, needs on the same or a coarser level, types without a tier exempt, phases from tiers, tier bounds. All other tests and reference checksums are unchanged.
