# Spike 4: Eigener StructurePlacement-Typ, Vanilla-Dörfer an Planknoten

> **Nachtrag:** Der Mixin für die Struktursets ist weg. `PlannedChunkGenerator.createState` filtert das Vanilla-Dorf-Set selbst.
> Der Mixin für die Dorf-Drehung (`JigsawPlacementMixin`) bleibt vorerst. Gleiches Testergebnis: 14 von 14 Dörfer mit Plan-Ausrichtung.

**Status:** beantwortet. Es geht mit zwei kleinen Mixins. Mit Klima-Bionen blieben 3 von 14 Knoten ohne Dorf (Ursache nicht belegt), mit planbestimmten Bionen traf jeder Knoten.

## Frage

Funktioniert ein eigener `StructurePlacement`-Typ, der den Plan auswertet, und lassen sich Vanilla-Strukturen darauf umschreiben?

## Wie Vanilla Strukturen platziert (aus dem Quelltext 26.3)

- `StructurePlacement` ist ein Interface: `isStructureChunk(ChunkGeneratorStructureState, chunkX, chunkZ)` und `codec()`. Typen liegen in
  `BuiltInRegistries.STRUCTURE_PLACEMENT` (eine Registry von `MapCodec`, wie bei den DensityFunction-Typen).
- `ChunkGenerator.createStructures` geht über **alle** Struktursets der Registry, deren Biome in der Biom-Quelle vorkommen, und fragt je Chunk
  `placement.isStructureChunk(...)`. Struktursets sind global, nicht pro Preset.
- Mehrere Strukturen in einem Set werden nach Gewicht gewählt. Scheitert eine (zum Beispiel am Biom), probiert Vanilla die nächste.
- `JigsawPlacement.addPieces` wählt die Drehung des Startstücks fest per `Rotation.getRandom(random)`. `JigsawStructure` ist `final`.
  **Die Ausrichtung ist also nicht per Daten steuerbar.**

## Aufbau im Test

- `PlanNodesPlacement` (`plannedworld:plan_nodes`): Ein Chunk ist Strukturchunk, wenn der Plan dort einen Siedlungsknoten hat.
- Struktur-Set `plannedworld:villages` mit den fünf Vanilla-Dörfern (per ID: plains, desert, savanna, snowy, taiga) und diesem Placement.
  Es wird keine Mojang-Datei kopiert.
- Mixin `ChunkGeneratorStructureStateMixin`: entfernt `minecraft:villages` aus der Liste der möglichen Sets (19 auf 18 im Overworld).
- Mixin `JigsawPlacementMixin`: leitet den einen Aufruf `Rotation.getRandom` um. Hat der Plan für den Chunk eine Ausrichtung, gilt sie. Der Zufallsaufruf selbst
  läuft weiter, damit alle folgenden Zufallswerte unverändert bleiben.
- Knoten: Der Selbsttest sucht per `BiomeSource.createUncachedResolver` 14 Positionen mit Dorf-Biom (Abstand mindestens 300 Blöcke) und setzt dort die Knoten.
  Danach werden 5 × 5 Chunks um jeden Knoten erzeugt und die Strukturstarts gezählt.

## Ergebnis

| Messung | Wert |
| --- | --- |
| Knoten | 14 |
| Dörfer an Knoten-Chunks | **11** (plains 7, snowy 2, taiga 1, savanna 1) |
| davon Drehung wie im Plan | **11 von 11** |
| Dörfer in den übrigen Chunks der 5 × 5-Umgebungen | **0** |
| Knoten ohne Dorf | 3 (alle mit Biom `plains` bei y=70 und auf Planhöhe, siehe unten) |

Vanilla wählt die passende Dorfvariante zum Biom von selbst. Die zufälligen Vanilla-Dörfer entstehen in der Planwelt nicht mehr.

## Wiederholung mit planbestimmten Bionen (Spike 2)

Mit der `PlanBiomeSource` statt Vanillas Klima-Bionen (derselbe Test, dieselbe Knotensuche): **14 von 14 Knoten mit Dorf, 14 von 14 mit Drehung wie im Plan, 0 Dörfer anderswo.**
Die drei früheren Ausfälle (alle `plains` am Knoten) traten also nur mit dem Klima-Biom auf. Plausibel ist, dass Vanilla das Biom am Startpunkt des Dorfs prüft, nicht am Knoten,
und es dort wegen des kleinteiligen Klimas ein anderes war. Das ist **nicht einzeln belegt**.

## Offen und Grenzen

1. **Drei Knoten ohne Dorf (nur mit Klima-Biom), Ursache nicht belegt.** Das Biom ist am Knoten und auf der Planhöhe `plains`, und in den Chunks wurde nicht einmal ein ungültiger
   Strukturstart angelegt. Die Hypothese "anderes Biom auf der Planhöhe" ist widerlegt. Nicht untersucht, ob das Gelände (Hang, Wasser) oder die Position
   im Chunk eine Rolle spielt. Vor Phase 5 klären.
2. **Erster Lauf: 0 von 14 Dörfern.** Dort lagen die Knoten in Ozean- und `lush_caves`-Biomen von Vanillas Klima, obwohl unser Gelände dort Land ist.
   Ohne ein vom Plan bestimmtes Biom (Spike 2) bleibt jedes Dorf vom Zufall der Klimakarte abhängig.
3. **Genauigkeit nur auf Chunk-Ebene.** Das Placement entscheidet pro Chunk. Wo im Chunk das Dorf steht, bestimmt Vanilla. Das ist nicht auf den Block des Knotens genau und
   nicht gemessen.
4. **Ausrichtung nur in 90-Grad-Schritten.** Eine beliebige Straßenrichtung gibt das Jigsaw-System nicht her. Die Straße des Plans muss zum Dorf passen (oder das Dorf wird
   an die nächste der vier Richtungen angeglichen).
5. **Zwei Mixins auf Vanilla-Typen** (`ChunkGeneratorStructureState`, `JigsawPlacement`). Beide eng begrenzt, beide können bei einem Update brechen.
6. **"Ist eine Planwelt" fehlt.** Im Test gelten die Mixins für jede Welt mit der Mod. Das muss an die eigene `BiomeSource` oder die Generator-Einstellungen gebunden werden,
   sonst verändert die Mod auch Vanilla-Welten.
7. **Nicht getestet:** `/locate`, Geländeanpassung unter dem Dorf aus dem Plan (Plateau), Dörfer außer den fünf Varianten, andere Strukturen (Außenposten, Ruinen).

## Folgen für die Mod

- Phase 5 ist machbar. Der Plan liefert pro Chunk "Knoten ja/nein" und die Ausrichtung (0, 90, 180, 270 Grad).
- Vanilla-Dörfer bleiben Vanilla-Strukturen, ein eigener Typ ist nicht nötig. Das erfüllt "Vanilla-Strukturen per ID referenzieren, keine Mojang-Dateien kopieren".
