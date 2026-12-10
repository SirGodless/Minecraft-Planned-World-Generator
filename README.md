# Planned World Generator

Fabric mod for Minecraft Java 26.x. It replaces the world generator with one that plans features (rivers, lakes, roads, later settlements) first and shapes the terrain around them afterwards. Details: [docs/entwurf-v2.md](docs/entwurf-v2.md) (design document, German); open points and the plan for the next milestone: [docs/open-points.md](docs/open-points.md).

**Status:** milestones 0 to 5 and the plan map and world overlay (6a, 6b) are done: core, bake and storage, terrain from the plan, hills, lakes, springs, rivers and roads, conditions, dependencies (`needs`) and plots with a first village (village, market, smith; see [docs/milestone-4.md](docs/milestone-4.md)), and the random mode: without a `plan.txt` the seed creates hills, lakes and villages ([docs/milestone-5.md](docs/milestone-5.md)). The world is built from a plan document that is baked once. There is no editor yet; a text file `<world>/plannedworld/plan.txt` serves as a developer tool (see [docs/example-plan.txt](docs/example-plan.txt) and [docs/example-village.txt](docs/example-village.txt)). `/plannedworld holo` shows features, plots and fields as hologram in the world ([docs/debug-hologram.md](docs/debug-hologram.md)). With the mod on the client, the key **M** opens a full screen map of the plan with all features and a teleport menu, and the key **O** draws bounds, shapes, plots and labels of the features into the world ([docs/plan-map.md](docs/plan-map.md)); the key **J** shows a side panel with the values of any field around the player, as the plan stores them and as the terrain uses them, and the map can lay any field over the terrain ([docs/field-views.md](docs/field-views.md)). Milestone 8a moved the land into the plan: continents are polygon features and the base height follows the distance to their coast ([docs/milestone-8a.md](docs/milestone-8a.md), [docs/example-continent.txt](docs/example-continent.txt); design in [docs/terrain-redesign.md](docs/terrain-redesign.md)). Milestone 8b makes the continents in random mode: growing blobs on a coarse grid, traced to polygons ([docs/milestone-8b.md](docs/milestone-8b.md)). Milestone 9a adds tiers to the feature types and assigns point features to the area that contains them ([docs/milestone-9a.md](docs/milestone-9a.md)). Milestone 9b adds landforms (mountains, plateau, water area, plain) that shape the base height, and generates them in random mode ([docs/milestone-9b.md](docs/milestone-9b.md), [docs/example-landforms.txt](docs/example-landforms.txt)). Milestone 9c makes plots features of their own (circle, rect, path, blob) that a plot generator places and that other features fill; village, market and smith stand in plots ([docs/milestone-9c.md](docs/milestone-9c.md)). The mod stays optional for clients.

## Layout

| Module | Content |
| --- | --- |
| `api` | Interfaces and data for extensions (feature types, fields, stages, shapers). Pure Java. |
| `core` | Implementation: plan document, registry, stages, baking and storage, terrain sampler. Pure Java, no Minecraft. |
| `base` | The built-in extension (base landscape and the feature types). Only uses `api`. |
| `mod` | The Fabric mod. Adapter to Minecraft (chunk generator, biome source); bundles `api`, `core` and `base`. |
| `docs` | Design document, open points, decisions; `docs/archive` holds the old phase 0/1 documents. |
| `tools` | Helper scripts (top view of a generated world, vanilla protocol probe, map protocol probe). |

## Build

Requires JDK 25. The Gradle wrapper downloads Gradle 9.8.2.

```sh
./gradlew build
./gradlew check   # includes the determinism tests (interpreter, C1, one CPU)
```

## License

[PolyForm Noncommercial 1.0.0](LICENSE) with additional permissions (server operation, API use by extensions). Source-available, not open source in the sense of the OSI. The additional permissions were written without legal review.

Official downloads exist only on the pages named by the author. Every release contains checksums.
