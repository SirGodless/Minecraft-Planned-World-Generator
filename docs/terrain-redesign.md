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

Open: tier as a field of the feature type or as a convention.

## 4. Fields

- **Land mask / coast distance** from tier 1. The base height rises smoothly from the sea floor over the shelf to a
  low plain a few blocks above sea level. The inland height is a continent parameter.
- **Landform field** from tier 2: one class per cell with soft transitions. Biomes, generators and the settlement
  search read this field instead of iterating over features.
- **Climate from geography** (feeds the biome rules, which stay as they are):
  - temperature from a zone and the height
  - moisture from the distance to water and coast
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

## 7. Risks and open points (not yet checked)

- The base replacement changes the map, the biomes and the reference checksums everywhere.
- Resolution of the landform field for worlds up to 1 million blocks per side: it has to be coarse; not measured.
- Plan size with many natural features in large worlds: not measured.
- Whether the generator mechanism (milestone 5) can run in phases by tier: not checked yet. Conditions currently see
  the input document without generated features (`docs/milestone-4.md`).
- Canyon as a modifier of a mountain region or as its own landform.
- How climate zones run: as strips or free, tied to height and coast.
- One or several continents.
- Shaping by priority already lets later features see earlier results (`groundHeight`, `protection`); how the tiers
  interact with that order has to be decided.
