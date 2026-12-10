# Code and documentation review (10 Dec 2026)

Review of the whole repository against the documents, done after milestone 9b, before the plot redesign (`docs/entwurf-v2.md` section 39). **Nothing in the code was changed.** Every statement below was checked in the sources; where something could not be verified it says so. Marks: **[OK]** matches, **[PART]** partly built, **[MISSING]** documented but not built, **[DIFF]** built differently from the document, **[STALE]** document out of date, **[DEAD]** unused code, **[HYGIENE]** cleanup.

## 1. Overview

| Module | Main code (lines) | Tests | Notes |
|---|---|---|---|
| `api` | 1,910 | in `core` | interfaces and records, no logic beyond `GeometryMath`, `Tiers`, `Id` |
| `core` | 6,526 | 4,205 (in `core`) | document, registry, resolver, baking, terrain sampler, layers, map raster |
| `base` | 3,952 | 262 | the built-in extension; depends only on `api` (checked in `base/build.gradle`) |
| `mod` | 2,335 main + 1,810 client | none | Fabric adapter, map, overlay, commands |
| `tools` | 3 Python scripts | | map probe, vanilla probe, world render |

- 225 `@Test` methods in `api`, `core`, `base`; no `@Disabled`, no `TODO` or `FIXME` anywhere. The mod has no tests (it needs Minecraft); it was checked on a dev server only.
- CI (`.github/workflows/check.yml`) runs `clean check :mod:build` and has been green on GitHub for 8a, 8b, 9a and 9b (checked with `gh run list`). `docs/open-points.md` still says it was never run.
- Not verifiable here: everything on the graphical client (map screen, overlay, field panel, key bindings). There is no graphical client in the build container.

## 2. Design document `docs/entwurf-v2.md` against the code

| Section | Statement | State |
|---|---|---|
| 2 Principles 1 to 9 | plan is the identity, seed only random, hand-placed is fixed, determinism, core without Minecraft | **[OK]**. Principle 6 (own features only use the public API): `base` compiles against `api` only. |
| 3 Document | version, size, seed, extensions with versions, block list, features, unknown fields preserved, missing extension aborts | **[OK]** (`PlanDocument`, `DocumentCodec`, `MissingExtensionException`). Additions not in the text: `Dimensions` (min_y, height, sea level), `random` flag. |
| 4 Feature model | all fields | **[OK]**. Children are stored relative to the anchor of the parent (`GridIndex` resolves them), `bounds` derived. |
| 5 Registration | schema with hard limits, geometry, influence, tags, `attachesTo`, `binding`, max per parent, category, priority, plot spec, conditions, needs, startup consistency checks | **[OK]**. **[DIFF]** "priority overridable per instance": `Feature` has no priority field, the type priority is the only one (`open-points.md` says the same). **[PART]** "terrain change allowed" exists only as `maxTerrainChange` of a plot, not as a general type property. |
| 6 Conditions | registrable blocks, `all` / `any` / `not`, weight and reason, declared reads | **[OK]**. Available: `near_water`, `height_range`, `temperature_range`, `near_feature`, `gentle_slope`. **[MISSING]** biome selection and population, named as examples in the text. |
| 7 Needs | create if missing, dependency order, cycles are start errors, depth limited | **[OK]** (`Resolver`). |
| 8 Parts and plots | parent provides plots, children request them | **[OK]**, circles only, to be replaced (section 39). Marked **[STALE]** already in the text. |
| 9 Validity | warning / error / not generated | **[OK]** (`DocumentValidator`, `Resolver`). |
| 10 Fields and stages | stages declare reads and writes, core orders them, cycles detected | **[OK]**. |
| 11 Random | stream from seed and feature ID, random mode is a generator | **[OK]** (`Generation`, `SplitMixRng`, `Hash64`). |
| 12 Baking and storage | tile pyramid, LRU cache, checksum, estimate, failsafe temp folder, async and cancel | **[OK]** for pyramid (`Pyramid`), cache (`BakedPlan`), checksums, estimate (`PlanBaker.estimate`), atomic replace (`<plan>.baking`, `.old`), cancel (`BakeOptions.cancel`). **[DIFF]** "fine data stored as the *difference* to the coarse layer": the fine layers are sparse layers of absolute values with a default (`FieldDef.sparse`), tiles exist only where features act. **[MISSING]** baker as a separate process or command line tool; user confirmation of the estimate (the mod rejects automatically, or bakes); Foreign-Memory API (not used, tiles of `float[]` instead); streaming bake. Baking runs synchronously at server start in `PlanProvider.bakeDefault` (progress logged). |
| 13 Chunk generation | own `ChunkGenerator`, data-driven biome source "any number of own biomes by data file" | **[OK]** generator. **[DIFF]** only vanilla biomes (`BiomeRules.ALL`); the preset has to list them all. `decisions.md` says the same. |
| 14 Underground | field `vertical` | **[PART]** the field exists on `Feature` and is stored; nothing uses it. |
| 15 Editor | | **[MISSING]** by plan. |
| 16 Decisions | 1 to 20 | **[OK]** except: 4 (priority per instance, see above), 14 (extension errors at chunk time: no extension code runs at chunk time any more, everything runs at bake time, so the "skip the feature in the chunk" path does not exist; bake-time messages are `shape.failed` etc.), 16 (binary format: done; text export is the developer format), 17 (JSON data layer: **[MISSING]**), 18 (languages: **[PART]**, see section 4). |
| 17, 19, 20 | spec deviations, v1 code, compatibility | **[OK]**. Compatibility goals with Distant Horizons and shaders: unverified on a client. |
| 18 Milestone table | | **[STALE]**, see section 3. |
| 21 Boxes | `build(box)` pure, decomposition test | **[OK]** (`TerrainBuilder`, `ColumnSink`, decomposition test). Pre-generation is dropped (section 28). |
| 22 Claims and collisions | claims with tag and distance, response chosen by the affected type, contributions with priority and hardness | **[OK]** (`ClaimSpec`, `ClaimResponse` `WARN` / `SKIP`, `Contribution` REPLACE / ADD / MAX / MIN). **[DIFF]** the document lists responses "reroute, bridge or tunnel, cut off, do not build"; only `WARN` and `SKIP` exist. Vertical claims: **[MISSING]**. |
| 23 Change objects | every edit is a change object | **[MISSING]**, no editor yet. |
| 24 Versions | core version stored, warning on mismatch | **[PART]** the binary format version (`DocumentCodec.FORMAT_VERSION`, a different major version is rejected) and the extension versions (warning `validation.extension_version`) are stored and checked. The baker version (`PlanBaker.BAKER_VERSION`) is written to the manifest but ignored when reading ("for information only"), so there is no warning when a plan was baked by another version of the core. |
| 25 Decisions | size limits, errors reported in three places, localisation from the start, determinism checker | **[PART]** localisation: see section 4. **[MISSING]** the "determinism checker" tool for extension authors; the checks exist as tests (`testInterpreter`, `testC1`, `testOneCpu` in `core/build.gradle`) and run for `core` only. |
| 26 Modules | `api`, `core`, `base`, `mod`, `editor` | **[OK]** without `editor`; JSON layer **[MISSING]**. |
| 27 to 38 | state of the milestones | **[OK]** for what was checked: block list, tile sizes, five fine layers, shaper table (priorities 40 / 30 / 30 / 20 / 10 match `BaseFeatures`), M8a to M9b. |
| 39 | plots as features | design only, not built. |

## 3. Outdated documents ([STALE])

- `docs/entwurf-v2.md`: header says "Stand 03.12.2026 ... milestones 0, 1 and 2 are done"; the milestone table (section 18) stops at 5 and still calls milestone 6 "Editor" (the code's milestone 6 is the plan map, 7 the field views, 8a to 9b the terrain redesign). Section 29 table: the `hill` tag and claim are as described; `base` 0.3.0 numbers are historic.
- `docs/terrain-redesign.md`: first lines say "draft ... Nothing in this document is implemented". Sections 3 (tiers), 4 (landform field, coast distance) and milestones 8a to 9b are implemented. The statement "inland height is a continent parameter" is **not** implemented (see section 5, "per continent height").
- `docs/open-points.md`: "State: after milestone 5". The CI note, the "next milestone" questions and the "known limitations of milestone 3 and 4" mix old and new. Rivers and roads in random mode are still open; per-world settings are still open.
- `docs/decisions.md`: "Stand 30.11.2026", describes v1 (spikes, carvers, mixins, "stage A/B"). The first entry still says the Spec principle 3 was replaced; the "Mixins: keine mehr" statement in `entwurf-v2.md` is consistent with the code (`plannedworld.accesswidener` only, no mixin config). Large parts are historic and should be marked so.
- `docs/plan-map.md`: says plots are cyan circles; correct today, will change with section 39. Says the map permission is level 2: correct (`Commands.LEVEL_GAMEMASTERS`, `MapServer`).
- `README.md`: status paragraph is current up to 9b; the `tools` row names two tools, there are three (map probe is missing).

No broken links or missing files were found in the Markdown files (checked by script).

## 4. Documented but not (fully) built

1. **Localisation.** All 62 message keys used in the core and in `base` (`bake.*`, `claim.*`, `condition.*`, `generation.*`, `plot.*`, `resolve.*`, `river.*`, `shape.failed`, `validation.*`) have no translation: `en_us.json` and `de_de.json` only contain the 62 keys of the mod interface, with identical key sets. Names of feature types, parameters and categories (`FeatureType.nameKey`) are not translated either, and the method is not used. Spanish does not exist. The document calls localisation "from the start".
2. **Rivers, springs and roads in the random mode.** Only hills, lakes, villages and (new) continents and landforms are generated.
3. **Conditions for biome and population.** Not built.
4. **Priority per instance.** Not built.
5. **Per-world settings** (densities, blob counts, generator weights): no place in the document. Generator values are constants (`ContinentLayout.Params.defaults`, `LandformGenerator` constants, `RandomGenerators`).
6. **Per-continent inland height** and inland seas (terrain redesign section 4): fixed profile in `BaseFieldsStage` (plain 12 blocks, sea floor -60).
7. **Temperature and moisture from geography** (milestone 10): `ClimateStage` still uses noise, height cooling only.
8. **Claims for plains** (9b): not built.
9. **Vertical claims, underground** (`vertical`).
10. **Coast control for landforms.** Raised landforms always fade out towards the coast over 400 blocks (`COAST_FADE` in `LandformStage`); a mountain cannot end in a cliff. Planned: parameter `coast_fade` and cliffs on plots (section 39).

## 5. Differences that can surprise ([DIFF], found in the code)

- **Tag `water` on `water_area`** (`BaseFeatures.waterArea`): hills, lakes and villages avoid features with the tag `water` by geometry distance, and `near_feature` defaults to `tag:water`. A generated water area therefore keeps hills, lakes and villages away and counts as water for the "near water" style conditions. Probably wanted, but it was not decided explicitly.
- **`LandformStage` reads only `coast_distance`.** The landform effect does not depend on the continent a polygon belongs to; a landform polygon that leaves the continent still raises the sea floor beyond the coast (faded by `smooth(1 + d / 150)`). The generator keeps polygons inside the continent; hand-placed ones are not checked.
- **`ContinentStage.Ring` is used by `LandformStage` and `LandformGenerator`** (package-private nested class of another stage). Works, but the class belongs in its own file.
- **`validRing`** (continent outline ladder) is in `ContinentGenerator` and is called from `LandformGenerator`: shared helper in the wrong class.
- **Two point-in-polygon implementations:** `GeometryMath.contains` (api, `double`) and `MapGeometry.inPolygon` (core raster, `float[]`). Spike 1 noted this; not unified.
- **Reference checksums changed with the new fields** (9b); the unaffected fields are still bit-identical (checked with `fieldsChecksumExcept`).
- **Lakes avoid the tag `landform`** (hills) but not `landform_area`: a generated lake can lie inside a mountain region or a plateau (it is shaped on top of the raised height).

## 6. Unused and dead code ([DEAD])

Found by a reference scan over all source sets (identifier appears once in main code):

- Unused in main code *and* in tests: `FeatureType.emptyTags`, `FeatureType.nameKey`, `Plot.distanceTo`, `ContinentLayout.Blob.withSpeed` (private record method), `BakedPlan.hasField`.
- Used only by tests (public convenience, can stay): `Feature.withAttributes`, `withParam`, `withRelations`, `withTags`, `PlanDocument.withBlocked`, `NeedSpec.require`, `BakeOptions.withCancel`, `withHeap`, `BakedPlan.verifyDeep` (planned for a check tool), `ExtensionRegistry.partsOf`, `TiledField.tileCount`, `Layer.categoryName`, `Layer.rgbOfFraction`, `LayerRaster.dequantize`, `MapFeature.shapePoints`, `MapGeometry.levelFor`, `OverlayPath.near`, `rectangle`, `BiomeRules.choose`, `BiomeRules.ruleId`.
- Unused imports (javac does not warn): `HoloCommand` (`ExtensionRegistry`), `FieldPanel` (`Mode`), `GridIndex` (`FeatureType`), `Generation` (`TreeMap`), `PlanStoreTest` (`RandomAccessFile`).
- No unused classes and no unused constants were found.
- The `PlotProvider` / `PlotRequest` / `PlotContext` / `Plot` / `PlotSpec` chain and `VillagePlots`, `Plots`, `PlotStage` are used, but only for circles; they are the code that section 39 replaces (consumers: `Resolver`, `ResolvedFile`, `ResolvedFeature`, `MapFeatures`, `HoloModel`, `PlanMapScreen`).

## 7. Hygiene ([HYGIENE])

- A compiled Python file is tracked: `tools/vanilla-probe/__pycache__/vanilla_probe.cpython-313.pyc`. `.gitignore` has no `__pycache__` entry.
- Large files: `PlanMapScreen` 833 lines, `Resolver` 538, `ExtensionRegistry` 519, `DocumentText` 486, `DocumentCodec` 470, `ContinentLayout` 443. Candidates for splitting when touched next; no problem today.
- `mod/run/` (dev server worlds) is ignored by git, fine.
- The `ContinentOutline` and `ContinentLayout` classes carry the milestone names in their Javadoc ("milestone 8b"), which will age; harmless.

## 8. Suggested order of cleanup (not started)

1. Documents: refresh the header and table of `entwurf-v2.md`, the status of `terrain-redesign.md`, `open-points.md`, mark historic parts of `decisions.md`, README tools row.
2. Remove the tracked `.pyc` and add `__pycache__/` to `.gitignore`; remove the unused imports; decide on `emptyTags`, `nameKey`, `Plot.distanceTo`, `hasField`, `withSpeed`.
3. Move `ContinentStage.Ring` and `validRing` into their own classes; unify the two point-in-polygon functions.
4. Message keys: either add the translation files or state in the document that keys are shown as they are for now.
5. Then milestone 9c (plots as features), which touches every consumer listed in section 6.

## 9. Done after the review (10 Dec 2026)

- Section 3 (outdated documents): refreshed the headers and tables of `entwurf-v2.md`, `terrain-redesign.md`, `open-points.md`, `decisions.md` and the tools row of the README.
- Section 6 (dead code): removed `FeatureType.emptyTags`, `Plot.distanceTo`, `BakedPlan.hasField`, `ContinentLayout.Blob.withSpeed` and all unused imports. `FeatureType.nameKey` stays (names of types come with the translations). The test-only helpers stay.
- Section 7 (hygiene): the tracked `.pyc` is removed, `__pycache__/` and `*.pyc` are ignored.
- Section 8.3 (shared helpers): `api.math` has `Mix`, `Smooth`, `ValueNoise` and `GeometryMath`; `PolygonRows` and `MaskOutline.validRing` are shared by the continent and landform generators.
- Package sorting (move only): `api` (model, condition, field, stage, generate, math), `core` (document, condition, registry, resolve, run, bake, util, layers, raster, terrain) and `base` (continent, landform, terrain, shape, settlement, random, grid).
- Mod: the tile request code of the map and the layer overlay is shared: `TileService` on the server (cache, running renders, limit per player, world check) and `TileTextures` on the client (texture cache, pending tiles, upload).

