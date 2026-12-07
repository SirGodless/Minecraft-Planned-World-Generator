# Field views: debug layers on the map and in a side panel (milestone 7)

A debug tool of the optional client part of the mod. It shows every field of the plan and the values derived from it, **twice**: as the plan stores it, and as the terrain really uses it (after blending with the features and including the fine noise). Same rules as the plan map: the client needs the mod, the server needs the mod too, and the player needs permission level 2. Vanilla clients are never addressed.

## Use
| Key (default) | Action |
|---|---|
| **J** | Side panel on and off (HUD, right edge) |
| **.** and **,** | Next and previous layer (also while the map is open) |
| **M** | Map; on the left a list of the layers: click one to lay it over the map, "Overlay off" removes it, "Plan values" and "Actual values" choose which of the two is drawn |

All keys can be changed in the controls (category "Planned World Generator").

### Side panel
For the selected layer and the area of 128 blocks around the player (a grid of 33 x 33 points, asked from the server about every 1.5 seconds or after 6 blocks of movement):
- two columns, **Plan** and **Actual**;
- for a continuous layer: ten values from the largest to the smallest value in the area, in equal steps (so the smallest and the largest and eight in between), each with its color from the scale of the map;
- for a layer of categories (biome, biome rule, surface block): the categories in the area with their share;
- **Here:** the value at the position of the player, in both columns;
- below, **all layers at the position** with plan value > actual value (one value if both are the same).

The panel is scaled down on small windows so that it fits.

## Layers
| Layer | Plan value | Actual value |
|---|---|---|
| `height` | height field of the plan (interpolated) | final height before rounding (blended with the target heights of the features, plus detail) |
| `temperature` | temperature field | with the fine noise of +-0.07 that the biome choice uses |
| `moisture` | moisture field | with the fine noise of +-0.09 |
| `terrain_weight` | weight of the target heights of the features (0 to 1) | the same |
| `terrain_target` | target height of the features (only where the weight is above 0) | the same |
| `terrain_protect` | protection of feature areas from the fine detail (0 to 1) | the same |
| `water_level` | stored water level of rivers and lakes (nothing where none is set) | level up to which water stands (at least the sea level) |
| `water_body_area` | area of the water body in square blocks (logarithmic scale) | the same |
| `coast_distance` | signed distance to the coast in blocks (positive on land, clamped to 1024) | the same |
| `surface` | stored surface block of features (roads, plots) | surface block of the column |
| `slope` | slope of the height field (height per block) | the same |
| `detail` | 0 | fine noise added to the height, in blocks (reduced by the protection) |
| `beach_band` | 3.75 (mean) | beach width with noise (2.5 to 5) |
| `biome` | biome chosen from the stored values alone (no noise, beach at its mean width) | the biome that is generated |
| `biome_rule` | rule that chose the plan biome | rule that chose the biome |

`biome_rule` shows **why** a biome is there. The rules in the order they are checked: water (`water.frozen` at t < 0.18, `water.deep` below -22, `water.warm` at t > 0.78, else `water.ocean`), `beach` (height above the sea below the beach width and slope < 0.7), `height.*` (above 72 blocks peaks, above 50 hills or snowy slopes: no climate involved), then the climate: `cold.*` (t < 0.25), `cool.*` (t < 0.45), `mild.*` (t < 0.72), `hot.*`; within a band moisture decides. Rivers override the rest (`river`). The temperature falls with the height (0.006 per block above the sea), so on hills the temperature layer shows the terrain as well.

Comparing **plan** and **actual** of `biome` shows where the noise moves biome borders; the speckle on the map comes from the noise on temperature and moisture.

## Colors
Fixed per layer, so a color means the same everywhere: temperature blue (cold) over cyan, green and yellow to red; moisture brown (dry) to blue (wet); height and target height like a relief map (the sea level at about a third of the scale from -100 to +220 blocks around it); `detail` blue-white-red around zero; other quantities violet to yellow; categories have fixed colors (biomes as on the map). Pixels without a value (no water level, no feature) are transparent on the map and a dash in the panel.

## How it works
- **Core** (`core.layers`, pure and tested): `TerrainSampler.probe(x, z)` returns a `Probe` with every intermediate value; `column(x, z)` is derived from the same code, so the world is exactly as before. `Layers` lists the layers, each with a getter for both values, a color range and a ramp; `LayerRaster` renders tiles (128 x 128 pixels, zoom levels like the map, 16 bit per pixel: the position on the color range, or the category id, 65535 = nothing) and samples the surroundings of a position. The pixel is the raw value at the center of its block square, **not smoothed** (unlike the terrain map): it is meant for looking at the data.
- **Packets** (`mod`, `map.MapPayloads`): `layer_tile_request` / `layer_tile_data` (layer, mode, level, tile; 32 KB), `around_request` / `around_data` (layer, position, radius; two grids of floats and the value of every layer at the center, named by layer id so that client and server need not list the layers in the same order).
- **Server** (`map.LayerServer`): tiles are computed on the two threads of the map, cached (512 tiles), at most 48 requests in flight per player; the surroundings one at a time per player. Permission and plan are checked like for the map.
- **Client** (`LayerClient`, `FieldPanel`, additions to `PlanMapScreen`): tile textures (160, least recently used), the panel as a HUD element, the layer list on the map. The coarse overview of the whole world is requested first, as for the terrain.

## Tests
- `LayersTest` in `core`: probe and column agree, every rule belongs to its biome, plan and actual differ where the noise acts (and are equal where they must be), quantizing keeps the values, ramps, tiles are deterministic and empty outside the world, a tile pixel equals the probe at its center, the surroundings have the center in the middle, and a reference checksum of the tiles of all layers in both modes (part of the determinism runs).
- `tools/map-probe/map_probe.py` with `LAYER=temperature MODE=1` (and `AROUND="x,z"`) asks the dev server for layer tiles and the surroundings. Checked: layer tiles arrive and give a plausible heat map, the surroundings give min, max and the center of both values and all layers at the center.
- **Not tested here:** the side panel, the layer list and the overlay on the map (no graphical client in this environment); they compile against the 26.3 classes. Please check on a real client: keys, the panel (both columns, ten values, scaling), clicking the list, the overlay on the map for several layers and both modes, German and English texts.

## Not included yet
- The ground carpet in the 3D world (a colored area around the player). The panel and the map overlay come first.
- Choosing the radius and the opacity.
- More values: the biome chain in more detail (which neighbor values were close to a threshold), the feature that owns a value.
