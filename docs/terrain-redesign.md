# Terrain redesign: natural world first (draft)

Status (10 Dec 2026): sections 1 to 4 describe the starting point and the design; milestones 8a, 8b, 9a and 9b are
implemented (records in `docs/milestone-*.md`), 9c is replanned (section 6, and `docs/entwurf-v2.md` section 39), 10 and
11 are not started. The text of sections 1 and 4 still describes the state before 8a where it says "today". Statements
about the code were checked in the sources when they were written; see `docs/code-review-2026-12.md` for the state of
the code. Open points are listed at the end and marked as such.

## 1. Problem

- The continent is only a rectangle border on top of noise. Land and sea come from chance, not from the plan.
- Moisture and temperature are noise (temperature also falls with height). Neither depends on coast, water or
  landforms. Biomes read both, so they look arbitrary.
- Features are shaped onto a noise terrain. If the terrain under a feature does not fit its shape, the result has
  edges, floating or sunken parts (volcano, canyon, cave entrance, settlement).

## 2. Principles

1. **The plan stays the source of truth.** Every natural structure is a feature in the plan: it can be edited by hand
   and is produced by the random mode. Only the order of generation is natural first, human second.
2. **Coarse to fine.** Continents, landforms, details, settlements, roads.
3. **The base height is smooth.** No large noise. Relief comes from features. Fine detail noise stays small.
4. **Adaptation is a shared mechanism**, not a property of single shapers (section 5).

## 3. Tiers

Every feature type gets a tier. The tier orders generation and shaping roughly; priority orders inside a tier.

| Tier | Examples |
|---|---|
| 1 continent | continent outline (polygon) |
| 2 landform | mountain region, plain, large water area, plateau (polygons) |
| 3 detail | hill, ridge, cliff, canyon (as modifier of a landform), volcano, lake, river |
| 4 settlement | village, market, smith |
| 5 network | roads, plots |

The generator mechanism of milestone 5 already runs generators in integer phases, and before every phase the whole plan
is computed, so a generator sees everything created so far (`docs/milestone-5.md`). The tiers map onto these phases, so
no new mechanism is needed. Two consequences:

- Every phase is one full plan run (16384 blocks with two runs took about 26 s). More phases cost more. A world of 65536
  blocks needed 251 s for the generation and 194 s for one plan run (spike 3 in section 6).
- Generated features that shape the terrain cannot carry the conditions of their place (they would see their own
  shape). The generator checks the place beforehand, as hills and lakes do today.

Decision: the tier is an **optional field of the feature type**. It only gives the rough phase in which the type is
generated. The real order is computed dynamically (dependencies, parents, priority); a type without a tier gets a default.

## 4. Fields

- **Land mask / coast distance** from tier 1. The base height rises smoothly from the sea floor over the shelf to a
  low plain a few blocks above sea level. The inland height is a continent parameter.
- **Landform field** from tier 2: one class per cell with soft transitions. Biomes, generators and the settlement
  search read this field instead of iterating over features.
- **Climate from geography** (feeds the biome rules, which stay as they are):
  - temperature: a mode chosen in the plan. Default `latitude`: colder towards the north and south border, warmest
    on the equator line (z = 0; the point (0, 0) is only its middle), minus the cooling with height. Further modes,
    for example `noise` (as today) and `flat`. The strength is a setting, so that small worlds can still contain all
    zones.
  - moisture from the distance to water and coast.
  - Features may influence the climate (a volcano warms its surroundings, a lake moistens). `ShapeContext` has no
    climate contribution today (only height, water and surface), so this is a new channel.
- The biome rules in `BiomeRules` keep their structure. Their inputs become meaningful.

## 5. Adaptive shapers: one shared mechanism

Goal: no feature that looks misplaced or leaves an edge. Instead of making every shaper adaptable on its own,
the feature type declares how it fits the ground and the core provides the mechanisms:

1. **Site check at placement.** A type declares tolerances (maximum slope, maximum height difference under its
   footprint, allowed landforms). Generators score candidate sites and drop those that do not fit.
2. **Anchor mode.** A type says whether its shape is relative to the local ground or absolute, and whether it may
   reshape the ground (bounded cut and fill, like `max_cut` and `max_fill` of the river shaper) or must adapt to it.
3. **Seamless blending.** The contribution weight falls to zero continuously at the border of every shape, with a
   limit on the height step per block at the border.
4. **Seam invariant as a test.** Like `noDryColumnNextToWaterIsLowerThanTheWaterSurface`: for each feature type the
   maximum height step at the border of its footprint is checked and reported as a warning. Edges from misplaced
   features then show up in tests and in the plan messages, not only to the player.
5. **Variants.** A type may offer variants for steep ground (terraces, stilts, cliff versions). The choice follows
   from the site analysis. Buildings use the same mechanism later.

Everything else stays Java in the shaper. A declarative rule language is not planned. Common building blocks (point,
line and area with an adjustable profile) are extracted when repetition shows up.

## 6. Milestones

Order as decided: continents, then landforms, then biomes. Zones and level by level generation follow. Sizes are
relative (S small, M medium, L large), not time estimates. Every milestone ends with the usual rule: full
`./gradlew clean check :mod:build` green before the commit, new reference checksums where fields change, a check on
the dev server, docs and an entry in `docs/entwurf-v2.md`. Worlds baked before keep their fields; the plan has to be
baked again (delete `<world>/plannedworld/plan`), as with the island border.

### Spikes before milestone 8 (done, results)

1. **Polygon support: works, with gaps.** Tested with a polygon type of 200, 5000 and 50000 vertices: text and binary
   round trips give identical documents, the validator reports nothing, `PlanRunner` runs with the feature, the large
   entry goes into the list of large entries of the `GridIndex`. Map and overlay have a drawing path for polygons
   (read in the code, not looked at: there is no graphical client in the build container). Gaps, all for 8a:
   - `GeometryMath.distance` between two polygons is quadratic: two polygons of 5000 vertices took 1.5 s per query
     (measured while another job ran). Conditions and claims with continents need a bounding box prefilter or a
     spatial structure. A public "contains point" test for geometries is missing too (needed to assign parents by
     containment); `MapGeometry.inPolygon` works on float arrays in the raster package only.
   - A single polygon of about 49000 vertices or more does not fit into one map block (`MAX_BLOCK_BYTES` 400000,
     8 bytes per vertex in the map payload). Not relevant at the planned vertex counts.
   - The check of generated features tests only the anchor (first vertex of a polygon) against the world, and the
     validator does not check a ring for self-intersection.
   - The anchor of a polygon is its first vertex and children lie relative to the anchor of their parent, so
     generated polygons need a stable first vertex.
2. **Grid resolution: the shape does not depend on it.** The prototype was changed so that all noise scales, the
   smoothing radius and the speck size follow the grid size. The same seeds at 160, 320, 640 and 1280 cells give the
   same land: the overlap with the 320 result (intersection over union) was 0.89 to 0.96 at 160 and 0.92 to 0.98 at
   640 and 1280; land share and number of continents stayed the same. Run time of the prototype (Node) grew about with
   the cell count: 0.05 s at 160, 0.15 s at 320, 0.6 s at 640, 2.8 s at 1280. Consequence: the continent grid can be
   coarse and fixed, for example 512 cells per side for every world size, and the coast below the cell size comes from
   the simplification tolerance and a seeded noise displacement. Open: how the number of blobs follows the world size.
3. **Cost of generator phases: much higher than assumed.** Measured with the base extension, random mode, 4 threads
   (container with 4 cores):

   | World size | Features | Generation (all phases) | One plan run |
   |---|---|---|---|
   | 4096 | 16 | 0.9 s | 0.2 s |
   | 16384 | 260 | 8.8 s | 6.3 s |
   | 65536 | 4166 | 251 s | 194 s |

   One plan run grows by a factor of about 31 for 16 times the area, so faster than the area. The measurement does not
   say which part costs most (coarse base fields, fine feature layers or the feature work). Extrapolated, 262144 would
   need on the order of an hour and a million blocks on the order of a day per plan run; this is an extrapolation, not
   a measurement. The assumption of section 25 of `docs/entwurf-v2.md` (about 5 hours for 1 million by 1 million) does
   not hold for the current pipeline. Consequences: a profile of the plan run (per stage) is the first task of
   milestone 8a, the continent and landform fields have to be coarse (a grid per world, not per 8 blocks), and the
   number of generator phases has to stay small until the cost is understood.
   **Update (milestone 8a):** the gaps are closed except the vertex limit of a map block and the stable first vertex.
   `GeometryMath.distance` computes the segment lists once and prunes with bounding boxes (the brute-force result is
   tested), `GeometryMath.contains` and `GeometryMath.selfIntersects` are public, the validator warns with
   `validation.polygon_self_intersects`, and the world check of generated features uses the bounds of the shape.
   Rings of 6000 vertices run a distance query in well under 2 s.
   **Update (measurement after a fix):** the cost in the table below was mostly a hash problem. `TiledField` keyed its
   tiles with a `Long`, whose hash `x ^ z` collides massively for neighbouring tiles. With a mixed hash key the run at
   65536 takes 56.0 s per plan run (generation 84.6 s, was 194 s and 251 s) and at 16384 3.4 s (generation 5.3 s).
   The extrapolations in the text below are therefore too pessimistic; they are not measured again.
4. **`bound`: exists.** A type is `FREE` (can stand alone, default) or `BOUND` (needs a parent, otherwise the
   validation error `validation.bound_without_parent`). Both name accepted parents with `attachesTo` (a type ID or
   `tag:...`); a `BOUND` type without `attachesTo` is a startup error. A canyon can therefore be `FREE` with
   `attachesTo` a mountain region (alone or attached) or `BOUND` (only as a child). No new mechanism is needed.

### Milestone 8: continents (tier 1)

*8a: continents in the plan and the smooth base height (L). Done, record in `docs/milestone-8a.md`.*
- Feature type `continent` (polygon) in `base`; hand-drawn continents in the text format.
- Field `plannedworld:coast_distance` (dense, 32 blocks per cell): signed distance to the coast in blocks, positive on
  land, clamped to plus or minus 1024. A separate land mask field was not needed: the sign is the mask.
- `ContinentStage` writes it (exact distance to the polygon edges through a bucket grid, sign by scanline parity). With
  no continent in the plan an implicit continent (rounded rectangle inset 10 percent of the world side, 128 to 640
  blocks) keeps land away from the border.
- `BaseFieldsStage` has no large noise any more: height is a profile over the coast distance (sea floor 60 below sea
  level reached after 700 blocks, a coast 1 above sea level, a plain 12 above sea level after 180 blocks inland, a
  gentle undulation of 6 blocks). Moisture is unchanged. Per-continent inland height is not done yet (constants).
- Field view `coast_distance`; map and overlay already draw polygons.
- The polygon gaps of spike 1 and the hash problem of spike 3 were fixed first (see the updates above).
- Risk that came true: every reference value changed; the old "island border" behaviour (base 0.6.0) is replaced.

*8b: generator by growing blobs (L). Done, record in `docs/milestone-8b.md`.*
- Generator `continents` (phase 0) with the method of section 11: blobs from the seed, ring of water blobs at the
  border, weighted growth with noisy step costs, majority filter, removal of specks.
- Minimum land share with the bisection factor, warning if it is not reached.
- Contour tracing and simplification to polygons (marching squares, tolerance about half a cell); lakes inside a
  continent are own water-area features (a polygon has no holes).
- Settings (default blob count, land share, minimum land share), all with hard bounds. **Not done:** the document has no
  place for settings of a generator yet; the defaults are constants (`ContinentLayout.Params`) with the hard bounds
  checked. A settings carrier needs its own decision (format change).
- **Blob count grows with the world size** (decision of the project owner). Default: proportional to the world side,
  16 at 16384 blocks, so 4 at 4096 and 64 at 65536, clamped to 4 to 250. The factor is a setting. Rationale: with a
  fixed count the continents of a huge world would be huge and few; proportional to the side makes them grow, but
  slower than the world. To be judged with the prototype and real worlds in 8b; the recommendation "up to about 40"
  of section 11 was made for a world of 16384 blocks.
- Tests: determinism for any thread count, land share reached, simplified outline against the traced contour
  (deviation and point count), border without land over many seeds, outlines are valid rings.
- Grid: fixed coarse grid (for example 512 cells per side) for every world size (spike 2). Risk: the generator needs
  a polygon-capable `GeneratorContext`; coast detail below the cell size needs the noise displacement.

### Milestone 9: landforms (tier 2) and the shared adaptation (M to L)

*9a: tiers, parents and dependencies (M). Done, record in `docs/milestone-9a.md`.*
- Optional `tier` on the feature type; the generator phases follow from it. Default tier for types without one.
- Parent assignment by containment: a hand-placed settlement is assigned to the landform that contains it, else to the
  continent, in the ocean to none (section 10). The registry checks that dependencies only point from the finer to the coarser level (at startup).
- Tests: assignment cases, rejection of upward dependencies, unchanged behaviour of existing example plans.

*9b: landform types (L). Done, record in `docs/milestone-9b.md`; the effect is in the coarse base height, claims for plains are not done.*
- Polygon types: mountain region, plain, plateau, water area. Partition of a continent into landforms by the same
  growing-blobs method (inside the continent, types by weights).
- Landform field (one class per cell, soft transitions) for biomes, generators and the settlement search.
- Shapers: plain (flat, a few blocks above sea), mountain region (ridge and peak profile with seeded noise per feature),
  plateau, water area. Claims: a plain refuses strong elevations (existing claim mechanism, `docs/entwurf-v2.md` section 22).
- Tests: plain stays within its height band, mountains reach their target, seam invariant (see 9c).

*9c (replanned 10 Dec 2026): plots as a general mechanism, before the detail features.* Design in `docs/entwurf-v2.md`
section 39 (German): plots are polygon features in the document, offered by any feature, declared as plot types, created by
conditions that return regions, filled by candidate features (one per plot, consume flag). The village is moved onto it.
Then the cliff and the other detail types are built on the plots, the settlement planner after that. The mountain also gets a
`coast_fade` parameter (0 to 400 blocks) for the coarse height at the coast. The part below is the older plan; the site check,
the anchor mode and the seam test stay in it, the "not through the plot mechanism" remark for details is obsolete.

*9c (older plan): shared adaptation mechanism and detail features (L).*
- Site check API on the feature type (maximum slope, maximum height difference under the footprint, allowed landforms),
  anchor mode (relative or absolute, may reshape within bounds), blending limit at the border.
- Seam invariant test per feature type (maximum height step at the border of the footprint), reported as a plan
  warning, in the style of `noDryColumnNextToWaterIsLowerThanTheWaterSurface`.
- Detail types: ridge, cliff (hard edge, 1 block wide transition is possible in the fine fields), volcano, canyon as a
  child of a mountain region (`in=<parent>`, line shaped, not through the plot mechanism).
- Existing hills, lakes and rivers are moved onto the mechanism where they violate the invariant; the others keep
  their shapers.
- Risk: every existing shaper may fail the new seam test and needs rework; keep the test as a warning first.

### Milestone 10: climate and biomes (M)

- Temperature mode in the plan: `latitude` (default), `noise`, `flat`, with a strength setting; cooling with height
  stays. Moisture from the distance to water and coast.
- New climate contribution channel in `ShapeContext` (volcano warms, lake moistens); no feature uses it before the
  channel and its tests exist.
- The biome rules stay; the biome map and the field views show the effect. The biome patches are checked again
  (the smoothing from the map can be reviewed once the base is smooth).
- Tests: temperature falls towards the poles and with height, moisture falls with the distance to water, the biome
  reference values are set again.

### Milestone 11: zones and level by level generation (L)

- Zones as data on a feature (section 9); today's `PlotSpec` and `PlotProvider` become the circular special case.
- Children search their place only inside matching zones; hand-placed children outside a zone stay and get a warning.
- Generation runs level by level inside a tier (section 10); the parents reserve their space before children are placed.
- Village, market and smith move onto zones; settlements get their parent by containment (9a).
- Tests: zone capacity and spacing, reservation before the next level, determinism, unchanged plots of the existing
  example plans (or new references with a reason).

### Not part of this draft

Buildings and their adaptation to the ground (resolved plan is ready), automatic rivers and roads (pathfinding
generators), the editor, exploration state, and the permission setting for the map.

## 7. Decisions

- **Continents** are polygon features. The seed produces as many as its density gives; hand-drawn polygons are added
  or fixed in the plan, and the generators plan around them (as for every feature today). The whole world stays
  computable from the seed. The same holds for every other area (landforms, water areas).
- **Climate** has modes in the plan; the default is the latitude gradient (section 4).
- **Canyon** is its own feature of tier 3 that is attached to a mountain region as its child (`in=<parent>`), not a
  modifier. Whether it may also be placed freely follows the "bound" setting of the type, as for market and smith
  (milestone 4; how `bound` is declared was not read yet). The plot mechanism of milestone 4 lays out circles, so it is
  not used for a line shaped canyon.

## 8. Risks and open points (not yet checked)

- The base replacement changes the map, the biomes and the reference checksums everywhere.
- Resolution of the landform field for worlds up to 1 million blocks per side: it has to be coarse; not measured.
- Plan size with many natural features in large worlds: not measured. Cost of several generator phases: see section 3.
- Continent outlines come from the growing-blobs method (section 11). The raster result becomes polygon outlines by
  contour tracing (marching squares on the lightly smoothed mask) and simplification with a small tolerance (about half
  a cell), so bays and peninsulas stay. A test compares the simplified outline with the traced contour (deviation and
  point count). `Geometry.Polygon` has one ring and no holes, so lakes inside a continent are own water-area features.
  The same method is used for landform partitions inside a continent. Open: finer coast detail below the grid
  resolution (for example displacement by seeded noise).
- How the tiers interact with the shaping order by priority (later features see earlier results through
  `groundHeight` and `protection`).

## 9. Zones inside a feature (new requirement)

Today a child declares a circular plot (`PlotSpec`) and the parent lays plots out in Java (`PlotProvider`, one
`Optional<Plot>` per child). Wanted: a feature declares as data where other features may lie inside it.

- A parent has zones. A zone has a shape (circle, polygon, corridor), a kind (tag), the types or tags it accepts, a
  capacity (count or density) and a minimum distance.
- Zones are drawn into the plan or produced by the type (for example valley floors with low slope inside a mountain
  region, an outskirts zone of a town).
- A child searches its place only inside matching zones.
- The same mechanism works on every level: continent holds landforms, a mountain region holds canyon, volcano and
  valleys for settlements, a town holds houses.
- Today's plot is the special case: a circular zone for one child that gets levelled.
- A zone says where something may go; a claim says where it may not. Both stay separate.
- A hand-placed feature outside a zone stays and gets a warning, like `resolve.not_met` and `plot.terrain_change`.
- The zones of a parent must be known before its children are placed (see section 10).

## 10. Generation order: level by level

Proposal: generate one level of the hierarchy at a time. First every direct child of every parent, then the children of
those, and so on, instead of finishing one child with all its descendants first.

- Later levels see all earlier levels complete, so no subtree takes space that a sibling of the same level needs.
- The generator mechanism of milestone 5 already computes the whole plan before every phase. One run per level means
  the number of runs follows the depth of the hierarchy, not the number of features.
- It prevents overlap only together with reservation: a parent has to claim its whole space (zones, claims) on its own
  level.
- Today the resolver creates the children of a village (market, smith) in the same pass as the village. That is
  close to depth first and hardly visible while villages are far apart.
- Dependencies between siblings (smith needs market) stay on one level.
- Stage tiers (section 3) and hierarchy depth are different orders; features without a parent (rivers, roads) have no
  depth. Proposal: the tier is the main order, level by level applies inside it.

Decision: a settlement is a **child of the landform area it lies in** (removed with it). A hand-placed settlement is
assigned automatically to the generated or drawn landform that contains it; without one to the continent; in the ocean it
has no parent. When an area is moved in the editor, its children have to be taken into account (later).

Decision: **dependencies only point downwards.** A child may depend on its parent and on siblings of the same level
(smith needs market, as today). A parent never depends on its subtree: it does not disappear because a child could not
be placed. If a parent wants a mandatory child (a village needs a market), the check belongs into the parent's site
check and the zone capacity (section 9). If a child still does not fit, the parent stays and a warning is reported.

## 11. Continents: growing blobs (prototyped)

A single page prototype (HTML, not in the repository) showed that the method gives usable continents.

- The seed produces the blobs: spawn point, growth speed (0.6 to 1.6) and type (land or water, by a land share).
- Every blob grows until nothing is free any more. A cell belongs to the blob that reaches it first (weighted
  distance, 8 neighbours). The cost of a step is noisy at two scales, which makes the borders irregular.
- **A ring of water blobs along the world border.** 28 water blobs sit on the border line and own a band of cells
  there from the start; they grow inwards slower than the others. Land therefore never touches the border (checked
  over 40 seeds; the thinnest water layer was 11 of 320 cells).
- The land is smoothed by a majority filter (5 by 5, 0 to 3 passes) and tiny specks are removed. Connected land is a
  continent; water that does not connect to the border is a lake.
- The result is deterministic for a seed. A run on a 320 by 320 grid takes about 0.2 s in a browser.
- **Number of blobs:** 4 to 250 are allowed, **the recommendation is up to about 40** (for 16384 blocks; the default
  grows with the world size, see milestone 8b). More blobs give more and more
  fragmented archipelagos with winding coasts; fewer, larger continents come from fewer blobs.
- With 16 blobs and 45 percent land blobs the result is typically 2 to 4 continents plus small islands, with 20 to
  35 percent land, because the water blobs limit the land. A minimum land share is part of the method, see below.
- The plan stores polygon outlines, which can be finer than the grid (one cell was 51 blocks at 16384 blocks).
  Hand-drawn polygons replace or add to generated ones.
- **Minimum land share:** the plan has a setting (the prototype uses 30 percent as default, 0 switches it off). If the
  land share is below it, the speed of all land blobs is multiplied by a common factor, found by a bisection between
  1 and 8 (8 steps; 4 was not enough for one of 40 test seeds). Spawn points, types and layout stay the same; only the land grows. The result stays deterministic
  for a seed, and a reroll of the whole layout is avoided. If even factor 8 does not reach the share, the best result
  is used and a warning is reported.
  Prototype, 40 seeds each: with 16 blobs the mean land share without the setting was 29.7 percent (lowest 13.7), with
  30 percent set the lowest was 30.0 and the mean factor 1.28 (largest 2.41); with 40 blobs 32.8 percent (lowest 18.9)
  and a mean factor of 1.08 (largest 1.66). The target was reached in all 80 runs. Cost: up to 9 runs, in the
  prototype 2 s in the worst case instead of 0.3 s.
