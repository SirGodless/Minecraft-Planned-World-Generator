# Milestone 8a: continents in the plan and the smooth base height

State: done. Design: `docs/terrain-redesign.md` (sections 6 and 11). This file is the English record of what was built.

## What it does
The land of a world now comes from the plan, not from noise. A **continent** is a polygon feature (`plannedworld:continent`); its outline is the coast. The base height is a smooth profile over the distance to that coast. Relief (hills, mountain ranges) is added by features.

- Hand-drawn continents work in the text format (`area` with `v x z` lines, see [example-continent.txt](example-continent.txt)). Generated continents come in 8b.
- **Without any continent** the world gets one implicit continent: a rounded rectangle inset from the world border by 10 percent of the world side (128 to 640 blocks). Land never reaches the border, as before, but the shape is now a plain rounded island, not noise.
- Features that need land (hills, villages, springs) behave as before: they ask the fields. Hand-placed features at sea stay valid but stand in water.

## The field `plannedworld:coast_distance`
- Dense, 32 blocks per cell, `StandardFields.COAST_DISTANCE`.
- Signed distance to the nearest coast in blocks: positive on land, negative at sea, clamped to plus or minus 1024 (`StandardFields.COAST_RANGE`). The sign serves as the land mask; a separate mask field is not needed.
- `ContinentStage` writes it: exact distance to the polygon edges (a grid of buckets holds the edges within the clamp range of each cell), the sign by a scanline parity test per row of cells. Cost is about the number of coast cells times the edges per bucket; it does not depend on the polygon count in a harmful way.
- Overlapping continents are not merged: the distance to the edge of each polygon counts. Continents should not overlap.
- A ring that crosses itself gives wrong signs; the validator warns (`validation.polygon_self_intersects`).

## The height profile (`BaseFieldsStage`, base 0.7.0)
With `d` the coast distance in blocks and `sea` the sea level:

| Zone | Height |
|---|---|
| sea, `d < 0` | `sea + 1 - 61 * (1 - (1 - t)^2)` with `t = min(1, -d / 700)`: steep at the coast, flat sea floor 60 blocks below sea level from 700 blocks out |
| land, `d >= 0` | `sea + 1 + 11 * smoothstep(d / 180)` plus an undulation of at most 6 blocks (noise at 2500 blocks, fading in over 400 blocks) |

With the implicit continent the shelf width is the inset if that is smaller than 700, so that the sea floor is reached at the world border. Moisture is unchanged; temperature still falls with the height. Per-continent inland height (a parameter of the continent) is not done: the constants above apply to every continent.

The old behaviour "island border" (base 0.6.0, [milestone-5.md](milestone-5.md)) is replaced. Worlds that were baked before keep their fields; delete `<world>/plannedworld/plan` to bake again.

## Fixes made on the way
- **`TiledField` hash:** the tiles were keyed by a `Long` whose hash (`x ^ z`) collides for neighbouring tiles. A mixed hash key made the plan run at 65536 blocks 3.5 times faster (194 s to 56 s). Key values and file format are unchanged.
- **Polygon gaps** found by the spike: `GeometryMath.distance` prunes with bounding boxes and computes the segment lists once, `GeometryMath.contains` and `GeometryMath.selfIntersects` are public, the world check of generated features uses the bounds of the shape, the validator warns about self-intersecting rings.

## Views
- Layer `coast_distance` in the field views (key J and the map): signed ramp from -1024 to +1024 blocks; plan value only (there is no separate actual value).
- Map and overlay already draw polygons (not looked at in a graphical client: there is none in the build container).

## Tests
`ContinentTest`: the field equals a brute-force distance with sign for a concave ring (over 5000 cells), height profile (plain, coast, bay, sea floor, monotonic fall), implicit continent, self-intersection warning, the example plan, determinism. `GeometryMathTest`: contains, distance against brute force, large rings, self-intersection. All reference checksums changed and were replaced.

## Not part of this milestone
Generated continents (8b), landforms and the shared adaptation (9), climate and biomes (10), zones and level by level generation (11).
