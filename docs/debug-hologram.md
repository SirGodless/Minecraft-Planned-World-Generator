# Hologram debug view

Shows what the plan contains inside the world, as outlines made of vanilla display entities. It is a tool for operators (permission level gamemaster) and changes nothing in the world or the plan. The entities are created on the server only (no client mod), so vanilla clients see them as well.

## Commands

| Command | Effect |
| --- | --- |
| `/plannedworld holo show [radius]` | Features around your position (default 128, 16 to 1024 blocks). |
| `/plannedworld holo field <name> [radius]` | Flat colored tiles of a field (default 48, 8 to 128 blocks), blue = low, red = high. The message names the scale (see below). |
| `/plannedworld holo follow [radius]` | Like `show`, but renewed while you move (default 96, 16 to 256 blocks). `follow off` stops it. |
| `/plannedworld holo clear` | Removes all hologram entities again and stops all following. |

**Follow mode:** the view is built around you and checked once per second. It is renewed after you moved 16 blocks. It stops when you leave the server, when you use `follow off` or `clear`, or when the stored resolution cannot be read. If you change to a dimension without a plan it waits until you are back. Each player has their own view.

`show` and `field` replace their own earlier result and can be shown together. From the server console use `execute positioned <x> <y> <z> run plannedworld holo show 200`.

## What `show` draws

- **Bounds** of every feature (influence radius and all children included) as a rectangle on the ground.
- **Shape**: white. A point is a small circle, a line follows its vertices, a polygon is closed.
- **Plots**: plot features (polygons with a shape definition) are drawn in cyan.
- **Beam and label** per feature: id, type, status, weight (if below 1), and the message keys of the plan run. Labels of features at the same place are stacked at different heights.
- **Color of the bounds, beam and label**: green = active, yellow = active with a warning, red = not generated (the reason is in the label, for example `resolve.not_generated`).

Features that were created by a dependency (`needs`) are marked "created" in the label, features of the random mode "generated".

## Field colors

The tiles run through six colors: blue, cyan, green, yellow, orange, red (stained glass). What a color means depends on the field:

- `temperature`, `moisture`, `terrain_weight`, `terrain_protect`: fixed scale 0 to 1. The same color always means the same value, also between calls.
- All other fields (`height`, `water_body_area`, `terrain_target`, ...): the colors are stretched over the smallest and largest value in the shown area. A flat area then still shows the whole rainbow, and colors cannot be compared between calls. The message gives the scale and the real value range.
- Sparse fields (`terrain_weight`, `terrain_protect`, `terrain_target`, `water_level`, `surface`) leave out cells that hold their default value. Dense fields draw every cell.

## Limits

- Display entities can only be placed where chunks are entity ticking. Shapes in other chunks are skipped; the message says how many. In practice the view reaches as far as the simulation distance around players, or as far as `forceload` areas.
- At most 3500 shapes per call; the message tells if the result was cut. Use a smaller radius then.
- Lines follow the ground at steps of 8 blocks, so they can float or dip a little on steep terrain.
- The view needs the stored resolution (`resolved.bin` in the baked plan). A plan baked earlier must be baked again: stop the server, delete `<world>/plannedworld/plan` (the document stays in `plan.txt`) and start again.
- The entities are saved with their chunks. They are removed when the server stops and when a chunk with leftovers (after a crash) is loaded.

## Implementation

`HoloModel` turns the stored `ResolvedPlan` into shapes (lines, labels, tiles) without Minecraft classes. `HoloSpawner` creates block and text displays; a line is a unit cube scaled to its length and rotated to its direction. The private setters of the display entities are opened with `plannedworld.accesswidener`. `HoloCommand` registers the commands.

## Locate

`/plannedworld locate <what>` (gamemaster) finds the nearest feature of the plan, like `/locate` for structures. `<what>` is a type (`village` or `plannedworld:village`) or the ID of one feature (`village_0001`, `v1/smithy`). The answer names the feature, the clickable coordinates (click = `/tp @s x y z`, the height comes from the terrain) and the distance, and how many of that type exist. Only features that exist count. If all of them are not generated, the answer says so with the first reason. Tab completion offers the types of the plan. For lines (rivers, roads) and shapes it names the nearest point. The data is the stored resolution, so the same rule applies as for `holo`: a plan baked earlier must be baked again.
