# Spike 1: Eigene DensityFunction-Typen in 26.x

**Status:** API-Analyse fertig (aus dem Server-Jar 26.3). Der Laufzeittest am Server steht noch aus.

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

## Offene Teilfragen für den Laufzeittest

1. **Wie kommt der Plan zum Sampler?** Der Knoten wird aus JSON gelesen und kennt den Weltplan nicht.
   Der Seed ist im `CompileContext` nicht direkt sichtbar, nur eine seed-abgeleitete `RandomSource`.
   Zu prüfen: Gibt es ein `ContextKey` im `SamplerContext` mit Seed oder Level? Sonst braucht der Plan einen
   Schlüssel, den sowohl Weltstart als auch Sampler berechnen können (zum Beispiel eine Weltkennung aus der Konfiguration).
2. **2D-Funktionen:** Eine Höhenkarte hängt nur von X und Z ab. Sie sollte `domainAxes() = AXIS_X | AXIS_Z` melden,
   damit der Compiler nicht für jede Y-Ebene neu rechnet.
3. **Registry-Sync:** Verlangt ein Client den Typ, wenn er in einer nicht synchronisierten Registry steht? Das gehört zu Spike 8.

## Plan für den Test

Ein Knoten `plannedworld:plan_height`, der eine feste Höhenkarte (zunächst eine einfache Testfunktion) liest,
in einem Preset als `final_density`-Teil, am Dedicated Server mit der Mod. Prüfung per Chunk-Probe und Screenshot-losem
Höhenvergleich.
