# Open points

State: after milestone 4 (see `docs/milestone-4.md`, and `docs/entwurf-v2.md`, sections 18, 29 and 30). The design document is German, this list is English.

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

## Known limitations of milestone 4
See `docs/milestone-4.md`, section "Not in milestone 4". Short: no houses yet (plots only level and mark the ground), villages only from the plan file, conditions cannot remove features that shape terrain themselves, no biome condition, plot kinds `center`, `inner`, `outskirts` only, no per-instance priority.
- **Test on a real client:** `docs/example-village.txt` (seed 7) shows a lake, a village with a market square (cobblestone) and a smith plot (gravel), and a generated village that does not exist. Not seen on a client yet.

## Housekeeping
- The design document `docs/entwurf-v2.md`, `docs/decisions.md` and the spec are German (translation on request). New documents are English.
- CI: `.github/workflows/check.yml` runs `./gradlew clean check :mod:build` on JDK 25 and keeps the mod jar as artifact. It was written without a run on GitHub; check the first run.
- Nether and End stay vanilla (decided); nothing to do.

## Milestone 5 (random mode: a seed produces a document)
Design: section 18, row 5, and the generator side of sections 6 to 8. To decide before starting:
1. **First generator:** which feature types does the generator place first (hills, lakes and rivers on the base landscape, then villages)? Suggestion: terrain features first, so the plan from a seed can be checked in the dev server before villages are placed.
2. **Weights:** conditions already return weights (`ResolvedFeature.weight`). Decide how weights turn into probabilities and counts (for example expected villages per area, rejection sampling with the weight).
3. **Where generated documents live:** the generator writes a normal document (origin `generated`, generator ID) that is baked like any other. Does the generated document replace `plan.txt` or sit beside it for inspection?
4. **Biome conditions:** publish the biome (or a coarse biome field) from a stage so that conditions can read it.
5. **Richer layouts:** plot kinds such as "near the market", rectangular plots, rotation. Needed before houses.
