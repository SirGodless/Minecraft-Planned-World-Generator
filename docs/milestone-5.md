# Milestone 5: random mode (a seed produces a document)

State: done. Design document: `docs/entwurf-v2.md`, sections 6, 11 and 18 (German). This file is the English record of what was built and decided.

## What it does
A document in **random mode** (`random on` in the text format) gets features from the generators of the extensions when it is baked. The result is a normal document (origin `generated`, with the generator ID) that is stored in the baked plan and baked like any other. Hand-placed features are fixed: the generators plan around them and never change them.

- **No `plan.txt`:** the default document is in random mode, so a new world gets its plan from the seed.
- **With `plan.txt`:** random mode is off unless the file has the line `random on`. Example plans keep their exact content.
- `<world>/plannedworld/generated.txt` is written after the bake for inspection (the whole document in the text format). It is never read. Hand-placed features belong into `plan.txt`.
- To get a new plan, stop the server, delete `<world>/plannedworld/plan` and start again, as for any plan.

## Decisions (the open questions of `open-points.md`)
1. **First generators:** terrain features first (hills, lakes), then villages. Rivers are not generated yet (see below).
2. **Weights:** rejection sampling. The number of features follows from a density per square kilometre (hills 0.6, lakes 0.25, villages 0.12). Positions are drawn uniformly. A place is kept if the conditions pass and a random number is below the product of the weights (`ConditionResult.weight`). A weight below 1 makes a place less likely, not impossible. A generator gives up after 60 attempts per wanted feature and reports `generation.shortfall`.
3. **Where generated documents live:** in the baked plan (`document.pwpd`), plus `generated.txt` next to `plan.txt` for reading.
4. **Biome conditions:** not done. The conditions `height_range`, `temperature_range` and `gentle_slope` cover what the first generators need; a biome field needs a decision on how coarse biomes are published (they come from the climate fields while sampling).
5. **Richer layouts:** not needed for this milestone (no houses yet).

## Mechanism
- API: `FeatureGenerator` (ID, phase, produced types, `generate`), `GeneratorContext` (document, feature index, random stream, conditions at a candidate, ground height, messages), `Registry.generator`.
- `PlanDocument.random`; binary field `D_RANDOM` (written only when on, so documents without it keep their bytes); text line `random on`.
- `Generation.run` (core) is called by `PlanBaker.bake` for documents in random mode:
  1. It removes the features that earlier runs of the active generators created, so running it again on its own result gives the same document.
  2. Generators run by phase, inside a phase by ID. Before every phase the whole plan is computed, so a generator sees fields, water and the conditions as they are with everything created so far. A generator is not run if all its types are blocked in the document (`block`), and the generators check their main type themselves.
  3. The output is checked (origin, produced types, unique IDs, position inside the world); a violation is an `IllegalStateException`, because it is a bug of the generator.
- The random stream of a generator depends on the seed, the generator ID and a key, never on the order or on threads. The result is the same for any thread count (tested, also in the interpreter, with C1 and with one core).
- The bake checks memory and disk again after the generation, because the generated features enlarge the fine layers.

## Island border (base 0.6.0, replaced in 0.7.0 by the continents of [milestone-8a.md](milestone-8a.md))
The base height falls to the ocean floor (60 blocks below sea level) towards the border of the world, over a zone of 6 percent of the world size (128 to 1024 blocks), so land never reaches the border. Found on a real client: with plain noise the landmasses were cut off at the border. Worlds that were baked before keep their fields; delete `<world>/plannedworld/plan` to bake again (the reference checksums of the tests changed with this version).

## Generators of the base extension (0.5.0)
| Generator | Phase | Makes | Conditions of the place |
| --- | --- | --- | --- |
| `plannedworld:continents` | 0 | `continent` polygons (since 8b, see [milestone-8b.md](milestone-8b.md)); the phases below were 0 and 1 before; they follow from the tiers of the types since 9a, see [milestone-9a.md](milestone-9a.md) | none |
| `plannedworld:hills` | 2 | `hill` (radius 60 to 250, height from the radius) | ground not deeper than 5 blocks under the sea; keeps away from water and settlements |
| `plannedworld:lakes` | 2 | `lake` (radius 15 to 70, depth 3 to 10) | ground 4 to 70 blocks above the sea, `gentle_slope` (weight); keeps away from water, settlements and hills |
| `plannedworld:villages` | 3 | `village` with a `smith` inside (the smith needs a market, which the core creates) | height 3 to 90 above the sea, `gentle_slope` (weight), `near_water` within 500 blocks (lakes of phase 2 or the sea); keeps away from water and settlements |

New condition `plannedworld:gentle_slope` (`max_slope`, `sample_distance`): fails above the limit, weight 1 on flat ground falling to 0 at the limit.

Features that shape the terrain themselves (hills, lakes) do **not** carry the conditions of the place. After the shaping they would see their own basin or hill, and a failure would remove a feature whose terrain stays (known limitation of milestone 4). The generator checks the place beforehand. Villages shape the ground only after the resolution, so their conditions are written into the feature and hold in the final plan too (tested).

## Cost
A world of 16384 blocks needs about 26 s for the first start (two plan runs for the generation, one for the bake). 161 hills, 67 lakes and 32 villages with their smiths for seed 7.

## Not in milestone 5 (and why)
- **Rivers, springs and roads are not generated.** Rivers need a source and a path to the sea or a lake (`river.no_start_anchor`, no automatic anchors), roads need a settlement graph. Both come with the pathfinding generators.
- No biome conditions (see above).
- The densities are fixed in the code. Per-world settings (density, set of generators) belong into the document and come with the editor. Until then `block <type>` switches a type off.
- Villages are plots and a smith; there are no houses yet.
- The generators do not look at the world spawn.
- `generation.shortfall` and `condition.gentle_slope.failed` have no translation files yet (like all other keys).
