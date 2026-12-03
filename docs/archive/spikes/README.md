# Spikes (Phase 0)

Stand: 30.11.2026, Minecraft 26.3. Jeder Bericht nennt Methode, Ergebnis und Grenzen. Zahlen aus dem Container (4 Kerne), nicht vom Zielsystem.

| Spike | Frage | Ergebnis | Bericht |
| --- | --- | --- | --- |
| 1 | Eigene DensityFunction-Typen mit Höhenkarte | **Ja.** API in 26.x komplett neu. 99,9 % der Spalten innerhalb 1 Block der Planhöhe (Carver aus) | [spike-01](spike-01-densityfunction-api.md) |
| 2 | Biome aus dem Plan (eigene BiomeSource) | **Ja, ohne Mixin.** 0 echte Abweichungen, Oberflächenregeln reagieren | [spike-02](spike-02-biome.md) |
| 3 | Wasser pro Spalte, auch über dem Meeresspiegel | **Ja, mit einem Mixin.** Der Fluid-Picker ist in Vanilla fest verdrahtet | [spike-03](spike-03-wasser.md) |
| 4 | Eigener StructurePlacement-Typ, Vanilla-Dörfer an Planknoten | **Ja, mit zwei Mixins.** 14 von 14 Dörfer mit Plan-Ausrichtung (mit Plan-Bionen) | [spike-04](spike-04-strukturplatzierung.md) |
| 5 | RAM und Zeit des Backens bei 8192² | **Größenordnung:** 5 s und rund 1 GB (Stellvertreter-Last, nicht das echte Backen) | [spike-05](spike-05-backen.md) |
| 6 | Zellgrößen der Noise Settings | **Spec überholt.** Zellgröße steht an der `interpolated`-Funktion, Gelände 4 × 4 × 8 | [spike-06](spike-06-zellgroessen.md) |
| 7 | Chunk-Zeit bei 4064 statt 384 Höhe | **Etwa proportional zur Höhe**, grob 6- bis 12-fach | [spike-07](spike-07-hoehe.md) |
| 8 | Vanilla-Clients können beitreten | **Protokollebene ja**, mit Positivkontrolle. Echter Client nicht getestet | [spike-08](spike-08-vanilla-clients.md) |
| 9 | Eigene Biome per Datenpaket, Vanilla-Client, Checkliste DH/Shader (Meilenstein 0) | **Ja.** Biom in Registry-Paket und Chunks, Vanilla-Client, Iris-Shader und Distant Horizons (Client) laufen. Hohes Preset und Distant Horizons (Client und Server, Vorgenerieren) laufen. Offen: Singleplayer mit Mod (Prüfung mit dem Editor) | [spike-09](spike-09-eigene-biome-clientcheck.md) |

## Mixins

Seit dem eigenen Chunk-Generator ist nur noch ein Mixin übrig. Die ersten beiden Zeilen sind erledigt (Branch `spikes-phase0` hat den alten Stand).

| Mixin | Ziel | Wofür |
| --- | --- | --- |
| `NoiseBasedChunkGeneratorMixin` | (entfernt) | war: Wasser pro Spalte, Carver aus. Jetzt im eigenen Generator |
| `ChunkGeneratorStructureStateMixin` | (entfernt) | war: Vanilla-Dörfer abschalten. Jetzt in `PlannedChunkGenerator.createState` |
| `JigsawPlacementMixin` | `JigsawPlacement.addPieces` (ein Aufruf) | Dorf-Drehung vom Plan (Spike 4) |

Der verbleibende Mixin sitzt auf einem Vanilla-Typ. Biom-Quelle (Spike 2), Strukturplatzierung (Spike 4) und der Chunk-Generator brauchen keinen Mixin.

## Was noch offen ist

- Ob ein **echter Vanilla-Client** die Welt rendern kann (Spike 8).
- Der Weg, wie der **Plan zum Sampler** findet (Vorschlag in Spike 1, im integrierten Server noch ungetestet).
- **"Ist eine Planwelt"**-Bedingung für die Mixins (Spike 2 schlägt die eigene BiomeSource vor).
- Messungen auf dem **Zielsystem** (Spikes 5 und 7).
