# Terrain redesign: natural world first (draft)

Status: draft for discussion. Nothing in this document is implemented. Statements about the current code were checked
in the sources (`BaseFieldsStage`, `ShapeStage`, `ShapeContext`, `Resolver`, `PlanRunner`, `BaseFeatures`); open points
are listed at the end and marked as such.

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

- Every phase is one full plan run (16384 blocks with two runs took about 26 s). More phases cost more; the effect on
  very large worlds is not measured.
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

## 6. Order of work

1. Continents and smooth base height (replaces the large noise in `BaseFieldsStage`).
2. Landforms: new types and shapers (mountain, plain, water area, cliff, canyon modifier, volcano), tiers,
   landform field, claims (a plain refuses strong elevations), the shared adaptation mechanism with the seam test.
3. Climate from geography and the biome check.

Settlements, buildings and roads on the finished natural world come after that and are not part of this draft.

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
- **Number of blobs:** 4 to 250 are allowed, **the recommendation is up to about 40.** More blobs give more and more
  fragmented archipelagos with winding coasts; fewer, larger continents come from fewer blobs.
- With 16 blobs and 45 percent land blobs the result is typically 2 to 4 continents plus small islands, with 20 to
  35 percent land, because the water blobs limit the land. A minimum land share is part of the method, see below.
- The plan stores polygon outlines, which can be finer than the grid (one cell was 51 blocks at 16384 blocks).
  Hand-drawn polygons replace or add to generated ones.
- **Minimum land share:** the plan has a setting (the prototype uses 30 percent as default, 0 switches it off). If the
  land share is below it, the speed of all land blobs is multiplied by a common factor, found by a bisection between
  1 and 4 (7 steps). Spawn points, types and layout stay the same; only the land grows. The result stays deterministic
  for a seed, and a reroll of the whole layout is avoided. If even factor 4 does not reach the share, the best result
  is used and a warning is reported.
  Prototype, 40 seeds each: with 16 blobs the mean land share without the setting was 29.7 percent (lowest 13.7), with
  30 percent set the lowest was 30.0 and the mean factor 1.28 (largest 2.41); with 40 blobs 32.8 percent (lowest 18.9)
  and a mean factor of 1.08 (largest 1.66). The target was reached in all 80 runs. Cost: up to 9 runs, in the
  prototype 2 s in the worst case instead of 0.3 s.
