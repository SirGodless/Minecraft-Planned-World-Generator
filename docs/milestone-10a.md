# Milestone 10a: wishes of features

Design: `docs/entwurf-v2.md`, section 40 (German). This file records what is built; the second part (features without a place,
wishes of the world, `random wishes`) is not built yet.

## What is built

- **Wishes** (`api.model.WantSpec`): target (a type ID or `tag:<tag>`), `min`, `max`, `chance` and `required`. A feature type names
  default wishes (`FeatureType.want`); a feature in the document can carry its own (`Feature.wants`). They are merged per target: an
  entry of the feature replaces the entry of the type with the same target, the other entries of the type stay (`WantSpec.effective`).
- **Hierarchical tags** (`FeatureType.hasTag`): `tag:farm` matches `farm`, `farm:grain` and `farm:grain:wheat`; `tag:farm:grain` matches
  `farm:grain` and what is below it, but not `farm:cattle` and not plain `farm`. This is used for wishes, `need`, `attachesTo` and the
  condition `near_feature`. There are no categories.
- **Text format:** `want <type|tag:name> [count=N | min=N max=M] [chance=P] [required]` after the feature; `count=N` is `min=N max=N`,
  `max=unlimited` is allowed, a missing `min` is 0, a missing `max` is `min`, the default chance is 1. `count=0` means "this feature
  wants none". The export writes the wishes of the feature only. The binary field is written only if a feature has wishes, so older
  documents keep their bytes and checksums. The validator reports a wish for an unknown type (`validation.unknown_want_target`).
- **Plots from wishes** (`core.plots.Wishes`, `PlotGenerator`): the number of features a parent wants is drawn from the seed, the
  parent and the target only (so the plot generator and the filler agree). A plot type that serves a wish is made only as often as the
  wishes need, whatever its own `count` says; empty plots that wait in the parent are used first; features that exist (by hand or
  from earlier) count for the wish.
- **Filling** (`PlotFiller`): the wishes come first (required first, then by the priority of the best target). For each missing
  feature all pairs of a target type and a free plot are looked at, and one is drawn by weight. Then what is still empty is filled by
  weight as before. A wish that cannot be met up to its minimum is a warning `wants.unmet`; the parent stays.
- **`need` with alternatives** (`NeedSpec.anyOf`): type IDs or `tag:<tag>`. The filler only offers a candidate whose need is met by
  what stands in the settlement or was made before it in the run, so the next candidate takes the plot instead (replace instead of
  delete). A generated feature whose need stays unmet after all still does not exist.
- **Village:** it wants `tag:market` (chance 0.9) and `tag:craft:smith` (chance 0.8); the market carries the tag `trade`, the smith
  (tag `craft:smith`) needs `tag:trade`. The plot types of the village have no own count any more.

## Not done

- Wishes whose target does not stand in a plot (a continent that wants 3 settlements) need a placer per type, and the
  density generators have to learn "exactly N, inside this area". Part two of this milestone.
- Features without a place, wishes of the world, `random wishes` (design doc 40.1).
- "per km²" in a wish.
- The message keys `wants.unmet` and `validation.unknown_want_target` have no translation yet.

## Reference values

The checksum of the generated random document (`RandomModeTest`) changed: villages now get market and smith by chance.
