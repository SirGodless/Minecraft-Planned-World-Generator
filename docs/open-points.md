# Open points

State: 10 Dec 2026, after milestone 9b. The sections "Known limitations of milestone 3 and 4" and "Next" are older; for what is built and what is not, see `docs/code-review-2026-12.md`, and for the plan `docs/terrain-redesign.md` and `docs/entwurf-v2.md` section 39. The design document is German, this list is English.

## Needs the project owner (tests on a real client or decisions)
- **License:** decide the final license before any publication (README currently names PolyForm Noncommercial 1.0.0 with additional permissions, written without legal review).
- **Distant Horizons and shaders with the new terrain:** retest after deleting the old DH data of the world. The vertical streaks in the sky seen in the milestone 2 test are unexplained (suspected stale DH data). The seed of the tested world is needed to reproduce coordinates (log line `Plan ready: ... seed N`).
- **Plan map screen (milestone 6a):** drawing, drag and zoom, selection, right click menu and teleport on a real client. The packets and tiles are tested with `tools/map-probe`, the screen is only compiled (`docs/plan-map.md`).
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
- CI: `.github/workflows/check.yml` runs `./gradlew clean check :mod:build` on JDK 25 and keeps the mod jar as artifact. It runs green on GitHub for every milestone push since 8a.
- Nether and End stay vanilla (decided); nothing to do.

## Next: rivers and roads in the random mode, houses, editor
Milestone 5 is done (`docs/milestone-5.md`). Questions for what comes next:
1. **Generated rivers and roads:** a river generator needs sources and a path to the sea or a lake (the shaper warns about a missing start anchor today), a road generator needs a graph between the settlements. Suggestion: springs and rivers first, then roads between villages.
2. **Per-world settings:** densities and the set of generators belong into the document (not the server configuration), so that a world keeps its meaning. Needs a document field and, later, the editor.
3. **Biome conditions:** publish the biome (or a coarse biome field) from a stage so that conditions can read it.
4. **Richer layouts:** plot kinds such as "near the market", rectangular plots, rotation. Needed before houses.
5. **Houses and the build stage:** the resolution is stored (`resolved.bin`), so the build stage can read it.
6. **Plan map follow-ups (see `docs/plan-map.md`):** settings for the 3D overlay (range, filter by type or state, switch off labels), a permission setting for the map (today level 2), translations of the message keys, exploration state and waypoints.
7. **Field views (see `docs/field-views.md`):** check the panel and the map overlay on a real client; then the ground carpet in the 3D world, radius and opacity settings, and a closer look at how close the values were to a biome threshold.
8. **Test on a real client:** random worlds (hills, lakes, villages), the bake time of about 26 s for a world of 16384 blocks at the first start.
