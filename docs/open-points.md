# Open points

State: after milestone 3 (see `docs/entwurf-v2.md`, sections 18 and 29). The design document is German, this list is English.

## Needs the project owner (tests on a real client or decisions)
- **License:** decide the final license before any publication (README currently names PolyForm Noncommercial 1.0.0 with additional permissions, written without legal review).
- **Distant Horizons and shaders with the new terrain:** retest after deleting the old DH data of the world. The vertical streaks in the sky seen in the milestone 2 test are unexplained (suspected stale DH data). The seed of the tested world is needed to reproduce coordinates (log line `Plan ready: ... seed N`).
- **Singleplayer with the mod:** only the dedicated server and the vanilla protocol probe were tested (`tools/vanilla-probe`). Singleplayer is checked together with the editor.

## Known limitations of milestone 3
- Lakes, springs and rivers get the biome `minecraft:river`, or `minecraft:frozen_river` where it is cold (so `/locate biome` has to name the right one). Verified: `/locate biome` finds both. Own lake biome later.
- The tall preset does not scale the terrain with the height (maximum terrain height about 230).
- Rivers: no rerouting, no waterfalls as a shape of their own (steps only through the gradient limit and a warning), no automatic anchors, no bridges. Roads cross rivers as a ford.
- No in-game commands yet (design document, section 23). Features can only be found by their coordinates in the plan file.
- Message keys (`river.no_start_anchor`, `claim.violation`, `shape.failed`, `bake.*`, `validation.*`) have no translation files yet. Plan: English as the main language, German and Spanish, with a notice that the translations are machine-made.
- Baking holds all fields in memory. Very large worlds are rejected beforehand; streaming bake comes with the editor milestone.
- `plan.txt` is a developer tool and is only read while no baked plan exists. Delete `<world>/plannedworld/plan` to bake again.

## Housekeeping
- The design document `docs/entwurf-v2.md`, `docs/decisions.md` and the spec are German (translation on request). New documents are English.
- No CI yet. A workflow running `./gradlew check` (JDK 25) is the obvious next addition.
- Nether and End stay vanilla (decided); nothing to do.

## Milestone 4 (conditions, dependencies, parts and plots)
Design: sections 6 (conditions), 7 (`needs`), 8 (parts and plots) of the design document. Goal: the smith example runs (a village with a market, a smith that needs the market).

To decide before starting:
1. **First parent type:** a simple village as a point feature with plots, or start with the plain mechanism (conditions and `needs`) on test fixtures and add the village afterwards?
2. **Which conditions first:** suggestion: near water (uses the water bodies of milestone 3), height range, biome choice, other feature present.
3. **Where conditions read data:** a stage has to publish the data (for example "connected water area with size"). Suggestion: an analysis stage `water_bodies` in `base`.
4. **Plots in the terrain:** do plots flatten the terrain through the same contribution mechanism as roads (suggestion: yes, hard contribution with a bounded `terrain change`)?
5. **Messages:** warning, error, not generated (design document, section 9). The core already carries the three severities; the editor display comes later.
