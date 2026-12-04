# Plan map (milestone 6a)

A full screen map of the plan in the game, opened with the key **M**. It shows the whole world from the plan, also where nobody has been, with all features on top. It is part of the optional client side of the mod: the server and the world work as before for clients without the mod (vanilla clients, and clients with the mod on servers without it).

## Use
- **M** opens and closes the map (key binding "Open plan map", category "Planned World Generator", can be changed in the controls).
- **Drag** with the left mouse button to move, **wheel** to zoom (0.25 to 256 blocks per pixel), arrow keys or WASD to move, `+` and `-` to zoom, **C** centers on the player.
- **Left click** selects a feature and shows its details (ID, type, state, weight, parent, plot, position, messages). Hovering shows the same as a tooltip.
- **Right click** opens a menu: teleport to the clicked point, copy the coordinates, and for each feature under the cursor (at most three, smallest first) teleport to it, show its details and copy its ID.
- Colors: green active, yellow warning, red not generated, white shape (point, line, polygon), cyan plot, pink the player. The thin rectangle around a feature is its bounds, the white frame the world border.

## Permission
The whole map needs permission level 2 (gamemaster), like `/plannedworld holo` and `locate`. The map shows the entire plan, which gives away a survival world, so it is a creator tool for now. Without the permission the screen says so. The teleport goes through the vanilla `/tp` command of the player, so the rules of the server apply a second time. A setting for who may use the map comes with the per-world settings (see `docs/open-points.md`).

## How it works
- **Terrain without chunks:** `core.raster.PlanRaster` computes tiles of 128 x 128 pixels from the terrain sampler alone (the same function the world generator uses). A pixel is the surface (biome class, water, road) and a shade byte (relief for land, depth for water). At zoom level `n` a pixel covers `2^n` blocks, levels 0 to 7. Pure and deterministic, with a reference checksum in the tests (`PlanRasterTest`, part of the determinism runs).
- **Features:** `core.raster.MapFeatures` turns the stored resolution (`resolved.bin`) into `MapFeature` records (state, bounds, shape, plot, messages) and encodes them in blocks of at most 400 KB. A world with 324 features needs about 25 KB.
- **Picking:** `core.raster.MapGeometry` (zoom level choice, point in polygon, distance to a line, ordering of features under the cursor), tested without any UI.
- **Packets** (`mod`, `map.MapPayloads`, registered on both sides, sent only on request of a client that has the mod):

| Packet | Direction | Content |
|---|---|---|
| `map_request` | client to server | checksum of the features the client already holds |
| `map_info` | server to client | status (`OK`, `UNCHANGED`, `DENIED`, `NO_PLAN`, `NO_RESOLUTION`), world size, sea level, checksum, number of feature blocks |
| `feature_block` | server to client | one block of features |
| `tile_request` | client to server | zoom level, tile x and z |
| `tile_data` | server to client | surface bytes and shade bytes (about 32 KB) |
| `teleport_request` | client to server | block x and z |

- **Server** (`map.MapServer`): tiles are computed on two background threads and cached (768 tiles, least recently used), requests of one tile by several players are computed once, at most 48 requests in flight per player, tiles outside the world are ignored. Features are encoded once per plan.
- **Client** (`mod/src/client`, entry point `PlannedWorldClient`): `MapClient` keeps the state and the tile textures (320 tiles, least recently used, released again), `PlanMapScreen` draws. While a tile is on its way the nearest coarser tile that is already loaded is shown scaled up, and the coarsest level for the whole world is requested first, so there is always something to see. The screen does not pause a singleplayer game (a paused server would not answer).

## Tests
- `PlanRasterTest`, `MapFeaturesTest`, `MapGeometryTest` in `core`.
- `tools/map-probe/map_probe.py`: a test client without Minecraft that speaks the protocol with the mod channels. It asks for the plan, the features and all tiles of a level, writes the stitched tiles as PNG and can request a teleport. Checked against the dev server: 324 features, 16 tiles of level 5 (a plausible map of the 16384 world), teleport (`Teleported ... -478.5, 115.0, -763.5`), `UNCHANGED` on a second request with the checksum, `DENIED` without operator rights, and the vanilla probe still passes.
- **Not tested here:** the screen itself (drawing, mouse, menu), because this environment has no graphical client (the asset host of Minecraft is blocked). It compiles against the 26.3 client classes. Please check on a real client: key, drawing, zoom and drag, selection, right click menu, teleport, translations (English and German).

## Not in milestone 6a
- The 3D overlay of bounds and markers in the world (milestone 6b).
- Exploration state (what has been visited), a minimap, waypoints, a legend window.
- Translation files for the message keys shown in the details (the keys are shown as they are).
- Rendering of the real chunks: the map shows the plan, not the placed blocks. Houses and other things that only exist after the build stage do not appear in the tiles.
