# Milestone 9c: plots as features

Design: `docs/entwurf-v2.md`, section 39 (German). This file records what is built.

## What a plot is now

A plot is a feature with a polygon geometry, its own type, ID and origin. It stands in the plan document, is drawn on the map and in
the world overlay (cyan), and can be placed, moved and deleted by hand. The old plot of a feature type (a circle that a provider in the
parent handed out while the plan was resolved) is gone: `PlotSpec`, `PlotProvider`, `PlotContext`, `PlotRequest`, `Plot` and
`VillagePlots` were removed, and with them `ResolvedFeature.plot()` and `created()`, the plot of `MapFeature`, `createIfMissing` of a
need and the version-1 layout of `resolved.bin` (now version 2).

- **Shapes** (`api.model.PlotShape`): `circle`, `rect` (with rotation), `path` and `blob`. The shape definition stays next to the
  polygon (`Geometry.Polygon.shape`); the polygon is its outline. The anchor of a plot polygon is the origin of its shape (the middle),
  so children of a plot (`at 0 0`) stand in the middle.
- **Plot types** (`FeatureType.plotRules`, `PlotRules`): a polygon type that is bound to its parents (`attachesTo`). Its conditions are
  the queries: a plot may exist where all of them hold. Rules: shape and area range, `count min/max`, `cover min/max`, `gap`, `fill`
  (the probability that a plot that fits is created), `bias` (`ANY`, `INNER` = as close to the anchor of the parent as possible,
  `OUTER`).
- **Plot generator** (`core.plots.PlotGenerator`, one per tier, ID `plannedworld:plots_tier<N>`): evaluates the queries on a grid in the
  parent (polygon, or the disc of a point with an influence radius), places plots (`PlotLayout`, blobs grow with `BlobGrowth`), keeps
  hand-placed plots and counts them for the limits. Plot types run in the order priority (higher first), then ID. A shortfall is a
  warning (`plots.too_few`).
- **Filling** (`core.plots.PlotFiller`, ID `plannedworld:plots_tier<N>_fill`, same phase, after the plot generator): feature types name the
  plot types they fit into (`fitsPlot`, which also binds them to those plots) and whether they use the plot up (`consumesPlot`).
  Candidates apply with their conditions (evaluated at the plot) and weights in the fixed order priority, ID. A point goes into the
  middle of the plot, a polygon takes its outline. A plot that already has a child is left alone.
- **Leveling** (`api.model.Leveling`, `base.settlement.PlotStage`): a feature with a `Leveling` that stands in an existing plot levels
  the polygon of that plot (mean height, soft bank of `max(4, 0.6 r)`, surface block).

## Village

Village, market and smith moved onto this mechanism (`BaseFeatures`): `plannedworld:market_plot` (circle r 9, `INNER`, count 1) and
`plannedworld:smith_plot` (circle r 6, `INNER`, count 1) are plot types of settlements. Their queries are the new conditions
`plannedworld:dry_land` (no water in or around the plot) and `plannedworld:flat_ground` (at most 4 blocks of change), which replace the
checks of the old provider. Market and smith fit into their plots and level them. The smith needs a market in the same settlement (the
closest parent that is not a plot).

Changed behaviour (decided by the project owner, 10 Dec 2026): the core no longer creates features and no longer assigns plots to
hand-placed children. A hand-placed market or smith needs a hand-placed plot (`docs/example-village.txt`); in random mode the plot
generator and the filler make them, a village gets its market plot first (it is nearest to the middle), the smith next to it. A smith
without a market in its village does not exist (generated) or gets a warning (hand-placed).

## Not done

- A hand-placed `blob` plot only has the seed outline in the document; growing it again from its definition (and when it is moved) needs
  a resolve-time step and comes later. Generated blob plots are stored grown.
- The blob `speed` has no effect on the result as long as the target area can be reached; it is kept in the definition for competing
  growth later.
- `path` plots are only hand-placed. No generator produces them.
- The message keys `plots.too_few`, `condition.dry_land.failed` and `condition.flat_ground.failed` have no translation yet.
- Cliff and the other detail types, and the settlement planner, build on this and are the next steps.

## Reference values

The village reference checksum (`VillageTest`) and the checksum of the generated random document (`RandomModeTest`) changed: plots are
levelled as polygons, and the generator now makes plots and their contents.
