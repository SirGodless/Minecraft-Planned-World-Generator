# Spike 3: Wasserfüllung abschalten oder überschreiben

> **Nachtrag:** Der Mixin ist weg. Der eigene Chunk-Generator setzt das Wasser pro Spalte selbst (`PlannedChunkGenerator`), Vanillas Fluid-Picker kommt nicht mehr vor.
> Gleiches Testergebnis: See 898/898, trockene Senken 0/16 mit Wasser, Meer 425/425. Der Mixin-Code liegt im Git-Tag `spikes-phase0`.

**Status:** beantwortet. Es geht, aber nur mit einem Mixin. Per Daten allein geht es nicht.

## Frage

Lässt sich Vanillas Wasserfüllung so überschreiben, dass der Plan pro Spalte bestimmt, wo Wasser steht
(auch über dem Meeresspiegel, und kein Wasser in Senken darunter)?

## Wie Vanilla in 26.3 Wasser setzt (aus dem Quelltext, Loom `genSources`)

- Ohne das optionale `aquifers`-Objekt in den Noise Settings gilt `Aquifer.createDisabled(fluidPicker)`:
  Eine Zelle mit Dichte ≤ 0 bekommt `fluidPicker.computeFluid(x, y, z).at(y)`.
- `FluidStatus(fluidLevel, fluidType).at(y)` liefert die Flüssigkeit bei `y < fluidLevel`, sonst Luft.
  Die oberste Wasserschicht liegt also bei `fluidLevel - 1` (bei Meeresspiegel 63 ist das y=62).
- Der `FluidPicker` entsteht in `NoiseBasedChunkGenerator.createFluidPicker(settings)` und ist **fest verdrahtet**:
  Lava bei `y < min(-54, sea_level)`, sonst Wasser bis `sea_level`. Gesteuert wird nur über `sea_level` und `default_fluid`.
- Folge: Per JSON ist weder Wasser über dem Meeresspiegel noch eine trockene Senke möglich.

## Basismessung (Vanilla-Verhalten in unserem Preset)

453 Senken (Planhöhe < 60): alle 453 haben Wasser. Jede Senke unter dem Meeresspiegel wird gefüllt.

## Lösung im Test

Mixin `NoiseBasedChunkGeneratorMixin` auf den Konstruktor von `NoiseBasedChunkGenerator`: Nur wenn die Noise Settings
`plannedworld:overworld` sind, wird das Feld `globalFluidPicker` durch `PlanFluidPicker` ersetzt. Der liefert pro Spalte
`FluidStatus(Wasserstand aus dem Plan, Wasser)` oder "kein Wasser". Es bleibt der Vanilla-Noise-Generator, ein eigener
ChunkGenerator ist nicht nötig (Spec, Prinzip 3 gilt weiter).

Testplan: drei feste Regionen (`SpikeWaterPlan`): See mit Wasserstand 100, trockenes Gebiet ohne Wasser, Rest Vanilla-Meer (63).
Messung am fertigen Chunk, 16 × 16 Chunks (9.216 Spalten, jede dritte Spalte pro Chunk).

| Region | Kriterium | Ergebnis |
| --- | --- | --- |
| See (Stand 100) | Spalten mit Gelände < 97: 898 | Wasser bei y=99: 898. Wasser bei y=100 (soll 0): 0 |
| Trocken | Senken (Planhöhe < 60): 16 | mit Wasser (soll 0): 0 |
| Meer (Vanilla) | Senken: 425 | mit Wasser: 425 |

Die Wassermenge in der Region "Trocken" ist klein (16 Senken), das Ergebnis ist ein Machbarkeitsnachweis und kein Belastungstest.
Bei den "Hügel"-Spalten der Meer-Region hat 1 von 6.310 Spalten Wasser bei y=63. Das war schon vor dem Mixin so (Basismessung: 1 von 7.811)
und stammt nicht von ihm. Die Ursache ist nicht untersucht.

## Grenzen und Risiken

1. **Mixin in Minecraft-Interna.** Der Hook sitzt auf dem Konstruktor und einem privaten Feld eines einzigen Vanilla-Typs. Das ist eng begrenzt,
   kann aber bei jedem Update brechen. Ein Test im Build, der den Hook prüft, ist sinnvoll.
2. **Ein Wasserstand pro Spalte.** Wasser füllt alle nicht-festen Zellen unter dem Wasserstand, also auch Höhlen darunter. Unter einem See sind Höhlen geflutet,
   unter trockenem Gebiet nicht. Für den Höhlenbau (Phase 7) braucht es dafür eine Regel, sonst entstehen ungewollte Fluten.
3. **Kein Rand zwischen Regionen.** Der Test hat harte Kanten (Wasserwand zwischen See und Umland). Ein echter Plan muss Wasserstände stetig halten
   und Ufer so formen, dass das Wasser nicht über Land steht. Das ist Aufgabe von Planer und Terrainformung (Phase 1 bis 3).
4. **Fließen.** Bei deaktivierten Aquiferen werden keine Flüssigkeits-Updates eingeplant (`shouldScheduleFluidUpdate = false`).
   Wie sich Seewasser später im Spiel an harten Kanten verhält, ist nicht getestet.
5. **Meeresspiegel bleibt 63.** Alles in Vanilla, das `getSeaLevel()` liest (Spawnregeln, Features), sieht weiter 63, auch wenn der See bei 100 steht.
   Nicht getestet, was das für Tiere, Pflanzen und Strukturen bedeutet.
6. **Lava** unterhalb von y=-54 bleibt wie in Vanilla.
7. **Nicht getestet:** die Alternative ohne Mixin (sehr tiefer `sea_level` plus Wasser per Feature über `BiomeModifications`).
   Sie würde Wasser erst in der Feature-Stufe setzen, nach Gelände und Oberfläche, und Vanilla-Features für Wasserpflanzen müssten darauf aufbauen.

## Folgen für die Mod

- Die blockgenaue Wasserstufe (Phase 4) hängt am Fluid-Picker. Der Plan muss pro Spalte einen Wasserstand liefern (`NO_WATER` für trocken).
- Der Picker wird pro Block aufgerufen. Er muss billig sein (Rasterzugriff, keine Allokation). Die Testversion allokiert pro Aufruf ein `FluidStatus`,
  das ist für Phase 4 zu optimieren.
