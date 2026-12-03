# Spike 2: Eigene BiomeSource, Biome aus dem Plan

**Status:** beantwortet. Es geht ohne Mixin, mit einer eigenen `BiomeSource` im Vanilla-Noise-Generator.

## Frage

Kann eine eigene BiomeSource (oder ein Wrapper) das Biom an jeder Position aus dem Plan bestimmen, sodass Flüsse, Sümpfe und Trockengebiete zusammenpassen?

## API in 26.3 (aus dem Quelltext)

Die Biom-API ist neu. `BiomeSource` verlangt:

| Methode | Zweck |
| --- | --- |
| `MapCodec<? extends BiomeSource> codec()` | Serialisierung, Typ in `BuiltInRegistries.BIOME_SOURCE` |
| `Stream<Holder<Biome>> collectPossibleBiomes()` | alle möglichen Biome (Vanilla filtert damit Struktursets) |
| `BiomeResolver createResolver(Climate.Sampler)` | liefert die Abfrage pro Biom-Viertel |

`BiomeResolver.getNoiseBiome(quartX, quartY, quartZ)` löst ein Biom-Viertel (4 × 4 × 4 Blöcke) auf. Die alte Form `getNoiseBiome(x, y, z, sampler)` gibt es nicht mehr.
`FixedBiomeSource` ist die kleinste Vorlage: Sie ist selbst ihr eigener Resolver.

## Aufbau im Test

- `PlanBiomeSource` (`plannedworld:plan`): ignoriert das Klima (`Climate.Sampler`) und liefert das Biom aus einer Plankategorie.
  Die fünf Vanille-Biome (ocean, river, swamp, desert, plains) stehen per ID im Preset-JSON, es wird nichts von Mojang kopiert.
- `SpikeBiomePlan`: Ozean, wo das Gelände unter dem Meeresspiegel liegt. Fluss als 10 Blöcke breites Band. Sumpf in 20 Blöcken Umgebung des Flusses (bei Gelände unter 100).
  Wüste nur in der trockenen Region aus dem Wasserplan. Sonst Ebene.
- Preset `plannedworld:planned` verwendet die Quelle statt `multi_noise`. Gelände und Wasser wie in den Spikes 1 und 3.

## Ergebnis (16 × 16 Chunks, 9.216 Spalten)

| Kategorie | Spalten | Biom wie im Plan | Oberster Block |
| --- | --- | --- | --- |
| Ozean | 556 | 491 | Dirt 200, Sand 128, Gravel 98, Stone 89 |
| Fluss | 420 | 365 | Gras 265, Gravel 120, Stone 33 |
| Sumpf | 1.074 | 968 | Gras 757, Gravel 242 |
| Wüste | 812 | 799 | **Sand 771 (95 %)** |
| Ebene | 6.354 | 6.271 | **Gras 5.636 (89 %)** |

- **Abweichung vom Plan:** 322 Spalten (3,5 %) zeigen nicht das Biom ihres Plan-Viertels. Alle 322 erklärt Vanillas Glättung: `BiomeManager.getBiome` versetzt
  jede Abfrage pseudozufällig um bis zu etwa ein Viertel, an Biomgrenzen kommt dann das Nachbarbiom heraus. Gezählt wurde als "echte" Abweichung nur, wenn auch
  **kein** Nachbarviertel das Biom hat: **0 echte Abweichungen**.
- **Vanillas Oberflächenregeln reagieren auf das Plan-Biom:** Sand in der Wüste, Gras in der Ebene.
- **Fluss:** Das Biom stimmt, der Boden ist aber meist Gras, weil unser Testgelände dort keinen Flussbett-Einschnitt und kein Wasser hat. Vanillas Flussboden (Sand, Kies, Ton)
  gilt nur unter Wasser. Das Gelände muss das Bett eingraben und die Wasserstufe (Spike 3) muss Wasser setzen. Das ist keine Aufgabe der Biom-Quelle.
- **Strukturen:** Mit planbestimmten Biomen trafen alle 14 Dörfer-Knoten (Spike 4) ein Dorf, mit richtiger Ausrichtung (14 von 14). Mit dem Klima-Biom waren es 11 von 14.

## Grenzen

1. **Auflösung 4 Blöcke plus Glättung.** Biomgrenzen sind etwa ±4 Blöcke unscharf. Ein Fluss-Biom unter etwa 8 Blöcken Breite wird unzuverlässig. Die Spec nennt Mindestbreiten für Flüsse, das passt.
2. **Gleichmäßig in Y.** Der Test liefert pro Spalte ein Biom für alle Höhen. Höhlenbiome (Phase 7) brauchen eine 3D-Regel.
3. **Klima bleibt im Noise-Router.** Spawn-Suche (`spawn_target`) und alles, was das Klima des Routers liest, läuft weiter auf Vanillas Klimarauschen und weiß nichts von unseren Biomen.
   Der Spawn kann deshalb an einem Ort liegen, der laut Plan Ozean ist. Nicht getestet.
4. **Kein Mixin nötig.** Das ist günstiger als bei Wasser und Strukturen: Die Biom-Quelle ist eine registrierbare Vanilla-Erweiterung.
5. **"Ist eine Planwelt".** Die Biom-Quelle ist die sauberste Stelle, um zu erkennen, ob eine Welt unsere ist (`biomeSource instanceof PlanBiomeSource`).
   Damit lassen sich die Mixins aus Spike 4 auf Planwelten beschränken. Noch nicht umgesetzt.
6. **Nicht getestet:** Feuchte-Logik (Wüste nie am Fluss), Übergangsbiome (Strand, Ufer), Biome im 3D-Raum, Client-Sicht (Farben von Gras und Wasser kommen aus dem Biom, das der Client aus den Chunk-Daten erhält).
