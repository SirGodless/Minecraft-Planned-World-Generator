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

## Mixins, die die Spikes verlangen

| Mixin | Ziel | Wofür |
| --- | --- | --- |
| `NoiseBasedChunkGeneratorMixin` | Konstruktor und `generateCarvers` von `NoiseBasedChunkGenerator` | Wasser pro Spalte (Spike 3), Carver (Höhlen, Schluchten) in Planwelten aus |
| `ChunkGeneratorStructureStateMixin` | `ChunkGeneratorStructureState.createForNormal` | Vanilla-Dörfer in der Planwelt abschalten (Spike 4) |
| `JigsawPlacementMixin` | `JigsawPlacement.addPieces` (ein Aufruf) | Dorf-Drehung vom Plan (Spike 4) |

Alle drei sitzen auf Vanilla-Typen und können bei einem Minecraft-Update brechen. Dichtefunktion (Spike 1), Biom-Quelle (Spike 2) und Strukturplatzierung (Spike 4)
brauchen dagegen keinen Mixin.

## Was noch offen ist

- Ob ein **echter Vanilla-Client** die Welt rendern kann (Spike 8).
- Auf **FULL** weicht ein Feature bis 15 Blöcke von der Planhöhe ab (Spike 1). Die Dichte selbst stimmt, Ursache nicht untersucht.
- Der Weg, wie der **Plan zum Sampler** findet (Vorschlag in Spike 1, im integrierten Server noch ungetestet).
- **"Ist eine Planwelt"**-Bedingung für die Mixins (Spike 2 schlägt die eigene BiomeSource vor).
- Messungen auf dem **Zielsystem** (Spikes 5 und 7).
