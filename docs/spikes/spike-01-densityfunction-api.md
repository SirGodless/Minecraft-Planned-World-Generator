# Spike 1: Eigene DensityFunction-Typen in 26.x

> **Nachtrag:** Die Mod nutzt diesen Weg nicht mehr. Seit dem Wechsel auf einen eigenen Chunk-Generator (`docs/decisions.md`) gibt es keine Dichtefunktionen
> und keine Noise Settings mehr. Der Code dieses Spikes liegt im Git-Tag `spikes-phase0`. Die Erkenntnisse zur API bleiben gültig.

**Status:** beantwortet mit Einschränkung. Ein eigener Typ lässt sich registrieren und treibt in einem eigenen Preset das Gelände
nach einer statischen Höhenkarte (Dedicated Server, 26.3). Offen bleibt, wie der Sampler den richtigen Plan pro Welt findet.

## Ergebnis des Laufzeittests

Aufbau: Typ `plannedworld:plan_height` (2D, liest `HeightRaster`), eigene Noise Settings `plannedworld:overworld`
(nur `final_density` und `chunk_surface_level` ersetzt, alles andere per ID aus Vanilla), Preset `plannedworld:planned`
über den Tag `minecraft:normal`. Der Server startet mit `level-type=plannedworld\:planned`.
Selbsttest: 8 × 8 Chunks um den Ursprung, 2.304 Spalten, Vergleich des obersten festen Blocks (ohne Laub und Stämme) mit `ceil(Planhöhe) - 1`.

| Stufe | innerhalb 1 Block | innerhalb 2 Blöcke | schlimmste Abweichung | Mittel |
| --- | --- | --- | --- | --- |
| TERRAIN (Dichte, Oberfläche, Carver) | 2.268 (98,4 %) | 2.279 | 8 | 0,092 Blöcke |
| FULL (mit Features) | 2.268 | 2.279 | 8 | 0,093 Blöcke |

- Die Dichtefunktion trifft die Planhöhe. Der Typ ist in `BuiltInRegistries.DENSITY_FUNCTION_TYPE` registrierbar, der Server nimmt das Preset an.
- Die Spalten mit mehr als 1 Block Abweichung lagen alle **unter** der Planhöhe und waren auf TERRAIN und FULL gleich. Bäume sind es also nicht.
  **Ursache: Vanillas Carver** (Höhlen und Schluchten aus den Biom-Daten). Beleg: Mit abgeschalteten Carvern (Mixin, nur für unsere Noise Settings)
  liegen auf TERRAIN 9.207 von 9.216 Spalten (99,9 %) innerhalb von 1 Block, die schlimmste Abweichung ist 2 Blöcke (vorher 14).
  Die übrigen Ausreißer (bis 15 Blöcke) sind **Strukturblöcke** (Magma, Obsidian, Netherrack, bemooste Steinziegel: Vanillas Ruined Portals), kein Geländefehler.
  Der Test erkennt Strukturen nicht, er überspringt nur Laub und Stämme.
- In 26.3 heißen die Chunk-Stufen `EMPTY`, `STRUCTURE_STARTS`, `STRUCTURE_REFERENCES`, `BIOMES`, `TERRAIN`, `FEATURES`,
  `INITIALIZE_LIGHT`, `LIGHT`, `SPAWN`, `FULL`. Die frühere Stufe `NOISE` gibt es nicht mehr. Dichte, Oberfläche und Carver laufen in `TERRAIN`.
- Die Mod läuft ohne Client-Code und ohne eigene Blöcke oder Items. Das ist Voraussetzung für Spike 8, getestet ist dort aber noch nichts.

## Frage

Lassen sich eigene DensityFunction-Typen in 26.x registrieren und in einem eigenen World-Preset aus einer statischen Höhenkarte lesen?

## Befund: Die API ist in 26.x neu

Die DensityFunction-Schnittstelle liegt jetzt im Paket `net.minecraft.world.level.levelgen.densityfunction`
und arbeitet mit **kompilierten Samplern**. Die alte Methode `compute(FunctionContext)` existiert nicht mehr.
Anleitungen und Quellcode für 1.21.x (auch Tectonic für 1.21.1) lassen sich deshalb nicht übertragen.

Die Schnittstelle `DensityFunction` verlangt:

| Methode | Zweck |
| --- | --- |
| `DensitySampler compileSampler(CompileContext)` | erzeugt den Sampler, der die Werte berechnet |
| `DensityFunction rewriteChildren(DfRewriteRule)` | Umschreiben von Kindknoten (Optimierung) |
| `Interval range()` | Wertebereich |
| `int domainAxes()` | von welchen Achsen die Funktion abhängt (`AXIS_X`, `AXIS_Y`, `AXIS_Z`, `NO_AXES`, `ALL_AXES`) |
| `MapCodec<? extends DensityFunction> codec()` | Serialisierung |

`DensitySampler` liefert Werte pro Blockposition (`sampleValue(SamplerContext, x, y, z)`) oder für ein ganzes Volumen
(`sampleVolume(SamplerContext, DensityBuffer, DensityVolume)`). Als Rückfall gibt es `sampleVolumeNaive`.
Werte sind jetzt `float`, nicht mehr `double`.

Registriert wird der Codec in `BuiltInRegistries.DENSITY_FUNCTION_TYPE`
(`Registry<MapCodec<? extends DensityFunction>>`).

`CompileContext` bietet nur `createNoiseSampler(Holder<NormalNoise>)`, `createRandom(Identifier)` und
`createEndIslandRandom()`.

## Wann steht der Plan bereit? (Zeitpunkt im Test)

Reihenfolge im Log des Dedicated Servers (Spike-3-Lauf, 26.3):

1. Der Konstruktor des `NoiseBasedChunkGenerator` läuft (Mixin-Log) auf `Worker-Main-1`, **vor** `SERVER_STARTING`.
2. Fabric-Ereignis `SERVER_STARTING`, Server-Thread.
3. Erster `compileSampler` unserer Funktion auf `Worker-Main-3`, rund 2 Sekunden **nach** `SERVER_STARTING`.
4. `SERVER_STARTED`.

Daraus folgt für die Plan-Verdrahtung (Vorschlag, bei dieser einen Beobachtung noch nicht abgesichert):
Ein Plan-Halter, der in `SERVER_STARTING` gesetzt wird (ein Server entspricht einer Welt), und Sampler und Fluid-Picker, die **lazy** beim ersten Zugriff
darauf zugreifen und laut scheitern, wenn der Plan fehlt. Eine feste Reihenfolge garantiert der Test nicht, deshalb nie im Konstruktor oder beim Laden zugreifen.
Zu prüfen im integrierten Server (Singleplayer). Sampler laufen auf Worker-Threads, der Plan muss sicher veröffentlicht sein (`volatile` oder `final`).

## Offene Teilfragen für den Laufzeittest

1. **Wie kommt der Plan zum Sampler?** Der Knoten wird aus JSON gelesen und kennt den Weltplan nicht.
   Der Seed ist im `CompileContext` nicht direkt sichtbar, nur eine seed-abgeleitete `RandomSource`.
   Zu prüfen: Gibt es ein `ContextKey` im `SamplerContext` mit Seed oder Level? Sonst braucht der Plan einen
   Schlüssel, den sowohl Weltstart als auch Sampler berechnen können (zum Beispiel eine Weltkennung aus der Konfiguration).
2. **2D-Funktionen:** Eine Höhenkarte hängt nur von X und Z ab. Sie sollte `domainAxes() = AXIS_X | AXIS_Z` melden,
   damit der Compiler nicht für jede Y-Ebene neu rechnet.
3. **Registry-Sync:** Verlangt ein Client den Typ, wenn er in einer nicht synchronisierten Registry steht? Das gehört zu Spike 8.

## Reproduzieren

```sh
rm -rf mod/run/spike-world
./gradlew :mod:runServer -Pspike
```

Voraussetzung: `mod/run/eula.txt` mit `eula=true` (EULA-Zustimmung des Entwicklers) und `mod/run/server.properties` mit
`level-type=plannedworld\:planned`. Beides ist nicht eingecheckt. Der Selbsttest (`SpikeSelfTest`) beendet den Server selbst.
