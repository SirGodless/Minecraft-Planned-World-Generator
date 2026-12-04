# Milestone 4: conditions, dependencies, parts and plots

Status: implemented and tested. Design: `docs/entwurf-v2.md`, sections 6 (conditions), 7 (`needs`), 8 (parts and plots), 9 (validity and messages). This file is English (new documents are English, see `CLAUDE.md`).

Goal reached: the smith example runs. A village with a hand-placed smith gets its missing market created (generated child, with a plot in the village); a village that fails its condition is not generated, and neither are its parts.

## What was built

**Extension interface (`api`)**
- `Condition` (registrable, read-only, names the fields it reads, parameter schema with hard bounds), `ConditionSpec` (type, parameters, nested conditions), `ConditionResult` (yes/no, weight, reason), `ConditionContext` (fields it declared, feature index, ground height, "underwater", nested evaluation).
- `Feature.conditions` (data of the feature). `FeatureType.condition(...)` gives default conditions that apply if a feature names none.
- `NeedSpec` / `FeatureType.need(...)`: "needs a feature of type T in the same parent", create it if missing or only require it.
- `PlotSpec` / `FeatureType.plot(...)` (a child's space: kind, radius, maximum terrain change, surface block) and `PlotProvider` / `FeatureType.plots(...)` (a parent type lays out plots for created children).
- `ResolvedPlan`, `ResolvedFeature`: the document after resolution (input features plus created ones, status per feature, plot). `StageContext.resolved()` for stages that run after the resolution. `StandardStages.RESOLVE`.
- `Stage.observesFields()`: reads a field at the stage's own place in the order without waiting for every writer (see "Stage order").
- `Registry.condition(...)`.

**Core**
- `Resolver` / `ResolveStage` (stage `plannedworld:resolve`, added by the core itself): see "Rules".
- `CoreConditions`: the combinations `plannedworld:all`, `plannedworld:any`, `plannedworld:not`.
- `ConditionChecks`: validation of condition use (unknown condition, unknown parameter, kind, hard bounds, nesting) for documents (`validation.*` errors) and for the defaults of a type (startup error).
- Registry checks (startup errors): unknown condition or need type, cycles between dependencies.
- Binary format: new feature field `F_CONDITION` (tag 12). Documents without conditions keep their bytes and checksum.
- Text format: `feature <id> <type> in=<parent>` (children, relative position), `condition <type> name=value ...`, blocks `condition plannedworld:any|all|not` ... `end`.

**Base extension `plannedworld:base` 0.4.0**
- Conditions: `near_water` (`max_distance`, `min_area`), `height_range` (`min`, `max`), `temperature_range` (`min`, `max`), `near_feature` (`target` = type ID or `tag:<tag>`, `max_distance`).
- Analysis stage `water_bodies`: connected bodies of water (rivers, lakes, sea) as the coarse field `plannedworld:water_body_area` (area in square blocks per cell).
- Feature types: `village` (point, `radius` 20–400, default 80, tag `settlement`, plot provider), `market` (bound to a settlement, max 1 per parent, plot kind `center`, radius 9, cobblestone), `smith` (bound, needs a market that is created if missing, plot kind `inner`, radius 6, gravel).
- `VillagePlots`: rings around the village center; start angle from the random stream of the requesting feature; a candidate needs distance to taken plots, no water in or around the plot, terrain that the type may level (`maxTerrainChange` 4), and the feature's conditions at that position.
- `PlotStage` (after the resolution): active features with a plot level the terrain as a hard contribution (mean height of the plot, soft transition `max(4, 0.6 × radius)`) and mark the plot with the surface block. Warning `plot.terrain_change` if a hand-placed plot needs more change than the type allows.

## Rules (`Resolver`)

- Conditions are evaluated at the position of the feature (for a feature that is being placed: at each candidate position of the plot search). All conditions must hold; the weight is the product (kept in `ResolvedFeature.weight`, used by the random mode later).
- **If conditions fail or a dependency cannot be satisfied:**
  - hand-placed feature: stays, warning `resolve.not_met`;
  - generated feature with `must_have`: stays, warning `resolve.not_met`;
  - other generated feature: `NOT_GENERATED`, message `resolve.not_generated` with the reason. Its dependencies are not created for it.
- Children of a feature that is not generated are not generated either (`resolve.parent_not_generated`).
- **Dependency (`needs`):** look for a feature of the needed type among the siblings (same parent). If one exists it is resolved first and must be active. If none exists and the need says "create", a generated child `<parent>/<type>` is created, placed by the plot provider of the parent and resolved like any other feature (its own conditions and dependencies, depth at most 8). Failure reasons: `resolve.no_plot_provider`, `resolve.not_attachable`, `resolve.cannot_create` (only point types), `resolve.no_plot`, `resolve.too_deep`, `resolve.need_missing`, `resolve.need_not_generated`.
- **Order:** within a parent: dependencies first (they are resolved on demand), then priority (higher first), then ID. Plots of fixed children (those that already have a position) are reserved before anything is created. Reservations stay even if a feature turns out not to be generated, so the layout of the other plots does not depend on that.
- Conditions see the **input document** (feature index without created features), terrain after the shaping stages and before the plots, and the fields they declare.
- The result is independent of the thread count and of the load order of extensions.

## Stage order
Hard edges (`runsAfter`) are followed first. Soft edges (a stage reads what another writes) are added unless they contradict a hard edge; write-write ties by ID are added unless the order is already fixed. Order of the base stages: `base_fields`, `climate`, `shape`, `water_bodies`, `resolve`, `plots`. The resolution reads the terrain that `shape` wrote and runs before `plots`, which write it again; the water analysis observes the terrain of `shape` (`observesFields`) and therefore does not wait for `plots`.

## Checksums
The new field `water_body_area` changes the combined field checksums. The fields of milestone 3 are bit-identical: the tests compare `fieldsChecksumExcept(water_body_area)` with the old values.

| World | Checksum (fields, SHA-256) |
| --- | --- |
| `PlanRunnerTest` empty world (4096, seed 12345) | `206faa5d0a35f523df6292a14285c3a19d0506716ac27136671fd5dbce5b467d` (milestone 3: `412ef6f7…`, same without `water_body_area`) |
| `ShapeTest` shaped world | `e139c6ea6693cbbbfa58b0c833ae4f62c61a3bef78cd9a5842072a76621a674a` (milestone 3: `1f460cc7…`, same without `water_body_area`) |
| `VillageTest` village world | `4d5b9066c5aadbec9520e1bb19614cd93ecb573169d0a3fbd1e59efe656364e4` |

## Tests
- `ResolveTest` (core, without the base extension): smith example, reservation of fixed children, no free plot, failure by origin and `must_have`, no dependencies for a failed feature, parts of a feature that is not generated, combinations, weight, default conditions of a type, conditions at the candidate position, startup errors (cycle, unknown need or condition), validator, binary and text round trip, thread count and extension order, stage order with writers before and later stages after the resolution.
- `VillageTest` (core with `base`): real terrain (seed 11): village near a lake exists and gets its market, villages that fail their water condition are not generated together with their parts, water bodies are measured, plots are flat, dry and marked, terrain far from the plots is unchanged, thread count, baking and text round trip, fixed reference checksum (also in the interpreter, with C1 and with one core).
- `docs/example-village.txt` is a plan with a village for the dev server (`plan.txt`).

## Not in milestone 4 (and why)
- No building of houses (the "build" stage is later). Plots only shape the terrain and mark the ground.
- No random generation of villages (milestone 5). Villages come from the plan file.
- Conditions on features that shape terrain themselves (hill, river, road) are evaluated after their shaping and cannot remove them. Conditions only decide about features whose effect comes after the resolution (parts with plots).
- Biome conditions are missing: biomes are derived from fields while sampling and are not published as a field yet.
- Plot kinds are only `center`, `inner`, `outskirts`; "near the market" style wishes (`plot:near_market`) come with richer layouts.
- Hand-placed plots are not checked against water (only the terrain change warning).
- The priority of a feature cannot be set per instance yet (type priority only).
- The resolution (created features, statuses, messages) is stored next to the fields as `resolved.bin` since the hologram debug view (see `docs/debug-hologram.md`). It is not part of the manifest and not of the checksums. Plans baked before that have no such file and must be baked again.
- Message keys `resolve.*`, `condition.*`, `plot.*` have no translation files yet (like all other keys).
