# Spielbare Welt: Planer am Chunk-Generator

Stand: 01.12.2026. Die Mod erzeugt Welten direkt aus dem Plan. Spike-Code und der letzte Mixin sind entfernt (alter Stand: Branch `spikes-phase0`).

## Aufbau

| Teil | Aufgabe |
| --- | --- |
| `planner-core` `ColumnSampler` | Pro Spalte: oberster fester Block, Wasserstand, Flussbett-Kennzeichen. Schneidet Flussbetten aus den geformten Flusslinien in das Höhenraster (Tiefe 1,5 bis 5 Blöcke nach Breite, weiches Ufer). Meer: Gelände unter Meeresspiegel. Seen: Wasserstand der Seezellen. Rein Java, getestet. |
| `PlanHolder` | Plan pro Seed, einmal berechnet (Welt 16384, Raster 2048: etwa 6 s beim Start), danach nur gelesen. Minecraft-Koordinate 0 liegt in der Mitte der Plan-Welt. |
| `PlannedChunkGenerator` | Füllt Chunks direkt aus dem `ColumnSampler`. `createState` lädt den Plan, hängt ihn an Biom-Quelle und merkt sich den Spawn. `getOrigin` liefert den Chunk der Siedlung, die der Weltmitte am nächsten liegt, dort sucht Minecraft den Weltspawn. |
| `PlanBiomeSource` | Biom pro 4×4-Viertel aus dem Plan, im Flussbett `river` oder `frozen_river`. Die erlaubten Biome stehen als Liste im Preset (alle IDs der Biomtabelle plus Flussbiome). |
| `PlanNodesPlacement` | Ein Chunk ist Strukturchunk, wenn der Plan dort eine Siedlung hat. Das Dorf wählt Vanilla nach Biom aus den fünf Dorftypen. |

Die Weltgröße (`world_size`, Standard 16384) und die Rasterzahl (`grid_size`, Standard 2048) sind optionale Felder des Generators im Preset.

## Getestet am Dedicated Server (Seed 3)

- Start ohne Fehler, Plan-Prüfsumme im Server gleich der Prüfsumme der Kommandozeile (`02266ea7...`).
- Weltspawn bei (2096, 90, -400), neben Siedlung 6 des Plans (2108, -388). Vorher (Testdaten) lag der Spawn bei (8, 64, 8).
- `/locate biome minecraft:river` findet einen Fluss. Im Siedlungschunk (-1012, -2260) entsteht ein Dorf (`village_plains`, Pfade). 225 Chunks um die Siedlung ließen sich erzeugen, alle im Status `full`.
- `/locate structure` findet die Dörfer nicht: Der Befehl kennt nur die Vanilla-Platzierungstypen. Eigene Suche kommt bei Bedarf.

## Noch nicht gemacht

- **Straßen und Brücken** sind im Plan, aber nicht im Gelände. Die Straßen auf Planhöhe zu ebnen und Brücken zu bauen gehört zu Stufe B und Phase 4.
- Kein Test mit einem echten Vanilla-Client und keine Prüfung mit einem sichtbaren Bild des Geländes (nur Serverlauf und Regionsdateien).
- Höhlen und Erze: Vanillas Features laufen (Bäume, Erze), Höhlen gibt es nicht.
- Dorfdrehung nach der Straße, Siedlungsgröße und -typ aus dem Plan.
- Die Plan-Berechnung beim Start blockiert 6 s. Für große Server später im Hintergrund oder mit Speicherung.
