# Milestone 9b: landforms (tier 2)

State: done (base extension 0.10.0). Design: `docs/terrain-redesign.md` (milestone 9). This file is the English record of what was built. Example: `docs/example-landforms.txt`.

## Types (base, tier 2, polygon)
`plannedworld:plain`, `mountains` (param `height` 30..900, default 260), `plateau` (`height` 10..400, default 70), `water_area` (`depth` 3..120, default 25). Tags `landform_area` and the specific name, category `landform_area`, priority 90. The tag `landform` is not used on purpose: hills use it, and lakes avoid it. Landform polygons lie inside a continent; where none is, the land is a plain (class 0), so a plain polygon is optional and the generator never makes one.

## Fields
- `plannedworld:landform` (32-block cells, default 0): the class of the cell (`StandardFields.LANDFORM_PLAIN/MOUNTAINS/PLATEAU/WATER`), read with `nearest`. For biomes, generators and the later settlement search.
- `plannedworld:landform_height` (32-block cells, default 0): the height that the landforms add to the base height, in blocks. Written by `LandformStage` (`plannedworld:landforms`, after the continents).

## Effect on the terrain
The effect goes into the **coarse base height**, not into fine shaper layers: a landform covers thousands of blocks, and one cell per block would cost gigabytes. `LandformStage` rasterises the polygons (the smaller wins where they overlap), blurs the amount of every landform with a box blur of radius 4 cells, applied twice (ramps about 280 blocks wide), and writes the offset:
`(mountains * ridge + plateau) * smooth(coast / 400) - 12 * waterMask - waterDepth`.
- **Mountains** multiply their height by a ridge shape of seeded noise (0.15 to 1 of the height).
- **Plateau** raises the land by its height, flat.
- **Water area** digs the plain away (12 blocks) and then its depth, so the land lies below sea level and fills with the sea. It is not a lake feature.
- Raised landforms fade out towards the coast over 400 blocks, so no cliff stands in the sea. `BaseFieldsStage` adds the offset to the profile and caps the result at 8 blocks below the world top.
- A world without landform polygons has exactly the same height as before (all other field checksums are unchanged; checked with `fieldsChecksumExcept`).

## Random mode
`LandformGenerator` (`plannedworld:landforms`, phase 1, from `Tiers.phaseOf(LANDFORM)`): each continent (hand-placed or generated) is rasterised on a 192 x 192 grid over its bounds. The seed count is area / 3 square kilometres, clamped to 3..60. Cheapest-path growth with noisy step costs gives irregular regions; the landform of a region is drawn: mountains 30 %, plateau 10 %, water area 10 %, plain 50 % (no polygon). The border of each region is traced as for the continents (`ContinentOutline.trace` for a general mask) and simplified. Regions below 400 x 400 blocks are dropped. Parameters are drawn per region (mountains 180..380, plateau 50..110, water 15..40). The random stream is `landforms/<continent id>`. IDs are `mountains_NN`, `plateau_NN`, `water_NN`.
Nothing is generated if the document has a landform polygon of its own (of any kind) or all landform types are blocked. Hills, lakes and villages in a landform get it as their area (9a).

## Layers
`landform` and `landform_height` for the map and the side panel (de/en names).

## Not part of this milestone
Claims for plains (a plain does not refuse elevations yet), shapers on the fine layers, a settings carrier in the document for the generator (seed density, weights), showing the landforms as outlines on the map (the layer shows them), the shared adaptation mechanism and the seam test (9c).

## Tests
`LandformLayoutTest` (base): valid rings inside the continent, determinism, different seeds. `LandformTest` (core): class field, zero offset without landforms, mountains and plateau raise, water area below sea level, ramps instead of steps, fade at the coast, thread count, the example plan. `RandomModeTest`: landforms generated, not generated if one is placed by hand, thread count, phases. Reference checksums replaced (new fields); the unaffected fields are checked with `fieldsChecksumExcept`.
