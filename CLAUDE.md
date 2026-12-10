# Conventions

- **Everything in the code is English**: identifiers, comments, log and error messages, message keys, feature type names and IDs, parameter names, example plans, test names. This also applies to new files in `docs/` unless stated otherwise.
- Code in `api`, `core`, `base`, `mod`, `tools` and the build files is English. Still German: the design document `docs/entwurf-v2.md`, `docs/decisions.md`, the spec and `docs/archive/` (historic). New and changed code is written in English right away.
- The project owner talks to the assistant in German. Chat answers stay German.

# Code structure

- **Look before you write a helper.** Shared math lives in `api.math` (`Mix` for hashing, `Smooth` for curves and steps, `ValueNoise`, `GeometryMath` for polygons), polygon rows and outlines in `base.grid`, hashing and rng in `core.util`. Do not copy a helper into a second class; move it to the shared place instead. Tile request code of the map and the layer overlay is in `TileService` (server) and `TileTextures` (client).
- **New classes go into the package of their purpose, not into the root package.**
  - `api`: `model` (document and feature data), `condition`, `field`, `stage`, `generate`, `math`. Only `Extension`, `Registry`, `Id`, `Blocks`, `Message`, `MessageSink` and `LocalizedText` stay in the root.
  - `core`: `document` (codec, text, validation), `condition`, `registry`, `resolve`, `run` (plan runner, generation), `bake`, `util`, `layers`, `raster`, `terrain`, `plots` (plot generator and filler).
  - `base`: `continent`, `landform`, `terrain`, `shape`, `settlement`, `random`, `grid`. Only `BaseExtension`, `BaseFeatures` and `BaseConditions` stay in the root.
  - `mod`: `map` (server), `client`, `debug`, `worldgen`.
- Sub packages of `base` do not depend on each other in a circle (`grid` knows no other sub package; the root package is only used for the type and condition names of `BaseFeatures`/`BaseConditions`). A class that is needed by two packages belongs in the lower one.
- Tests live in the package of the class they test.
