# Milestone 8b: generated continents (growing blobs)

State: done (base extension 0.8.0). Design: `docs/terrain-redesign.md` (sections 6 and 11). This file is the English record of what was built.

## What it does
In random mode (no `plan.txt`, or `random on`) the generator `plannedworld:continents` (phase 0) makes the polygons of the continents from the seed. The base height of milestone 8a follows them. A world is no longer one rounded island but a set of continents and islands with irregular coasts.

- **Hand-placed continents replace the generated ones.** If the document has any `continent` feature of its own, the generator makes nothing. Blocking the type (`block plannedworld:continent`) stops it too. Then the implicit continent applies, as without random mode.
- Features of the other generators need land, so they now run later: hills and lakes in phase 1, villages in phase 2 (they were 0 and 1). Milestone 9a moved them to 2 and 3, because the phases follow from the tiers of the types ([milestone-9a.md](milestone-9a.md)). The documents of earlier bakes are not affected, but the random stream of a world with the same seed gives a new plan, because the land is different.

## Method (`ContinentLayout`)
On a **fixed grid of 512 x 512 cells** for every world size (spike 2: the shape does not depend on the resolution):
1. Blobs from the seed: a spawn point, a growth speed of 0.6 to 1.6 and a type (land with 45 percent probability, at least one land and one water blob). Spawn points keep a distance that relaxes when places run out.
2. A **ring of slow water blobs** (speed 0.3 to 0.8) sits on the border line, with a band that is theirs from the start. Land therefore never touches the border.
3. Every blob grows until nothing is free; a cell belongs to the blob that reaches it first (weighted distance over 8 neighbours). The cost of a step is noisy at two scales (irregularity 0.7), which makes the borders irregular.
4. One pass of a majority filter, the outer two cells cleared, land pieces below 40 prototype cells removed, **water that does not connect to the border becomes land** (a polygon has no holes; inland seas and lakes of this size do not exist yet, the `lakes` generator scatters small lakes).
5. **Minimum land share** (30 percent): if the share is lower, the speed of all land blobs is multiplied by a common factor found by a bisection between 1 and 8 (8 steps); layout and spawn points stay. If even 8 does not reach it, the best result is used and the warning `generation.land_share_not_reached` is reported. In 40 test seeds the factor was above 1 for 20 and at most 4.25 (the range 1 to 4 failed for one seed, hence 8).

**Blob count:** grows with the world size, proportional to the side: 16 at 16384 blocks, 4 at 4096, 64 at 65536, between 4 and 250. The ring has 7/4 as many blobs as the layout (at least 16).

## Outline (`ContinentOutline`)
1. The mask is blurred with a 3 x 3 average; the contour at 0.5 is traced by marching squares (interpolated on the cell edges, so the coast is smooth below the cell size; saddles joined by the value of the centre). Necks of one cell break, so a continent falls into two polygons there. Loops in the other direction (holes) are dropped.
2. **Detail:** every contour point is moved along the normal by a seeded noise of two scales, at most 0.35 cells (about 11 blocks at 16384).
3. **Simplification** with Douglas-Peucker, tolerance 0.2 cells, so the details stay (a continent of 16384 blocks has 150 to 400 vertices).
4. The ring must not cross itself (`GeometryMath.selfIntersects`). If it does, the generator tries again without detail and with a finer tolerance (0.2, 0.1, 0.03 cells); a ring that stays invalid is dropped with the warning `generation.continent_dropped`.
5. The **first vertex** is the one with the smallest z (then x), rounded to 0.1 blocks, so the anchor is stable. Continents are numbered `continent_01`, `continent_02`, ... by area, largest first.

The result is deterministic for a seed and does not depend on the thread count (the layout runs sequentially).

## Fixes made on the way
- The bake estimate counted the bounds of a continent as area of the fine layers, which rejected a plan for lack of memory (one continent covers most of the world). Features whose type has no shaper and no plots do not count any more: nothing writes the fine layers for them.

## Not done
- **Settings in the plan** (blob count, land share, minimum land share): the document has no place for settings of a generator. The defaults are constants with hard bounds (`ContinentLayout.Params`). A settings carrier needs its own decision, because it changes the document format.
- Per-continent inland height; inland seas (needs a water-area feature); look at the result on the map in a graphical client (there is none in the build container, the polygons are checked by tests).

## Tests
`ContinentLayoutTest` (base): blob count by world size and hard bounds, determinism, no land at the border and the minimum share reached over 24 seeds, an unreachable minimum, outlines are valid rings inside the world whose area matches the mask within 10 percent (12 seeds), the first vertex, the deviation from the contour. `RandomModeTest`: continents come first, villages stand on a continent, thread count does not matter, a hand-placed continent replaces the generated ones, blocking stops the generator, new reference checksum.
