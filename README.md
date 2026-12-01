# Planned World Generator

Fabric-Mod für Minecraft Java 26.x. Ersetzt den Weltgenerator durch einen, der zuerst Flüsse, Siedlungen und Straßen plant und das Gelände danach um diese Features formt.

**Status:** Phase 0 (Setup und Spikes) und Phase 1 (Planer Stufe A) sind fertig. Die Mod erzeugt jetzt eine Welt nach dem Plan (Gelände, Flüsse, Seen, Meer, Biome, Dörfer an den Siedlungsplätzen). Straßen, Brücken und Geländeformung um Straßen fehlen noch (Stufe B).

## Aufbau

| Modul | Inhalt |
| --- | --- |
| `planner-core` | Der Weltplan. Reines Java, keine Minecraft-Abhängigkeit. Läuft per Kommandozeile, ist unit-testbar. |
| `mod` | Die Fabric-Mod. Bindet `planner-core` ein und verbindet den Plan mit der Weltgenerierung. |
| `docs` | Spec, Spike-Ergebnisse, Phase-1-Planer und Entscheidungen. |

## Karte erzeugen

```sh
./gradlew :planner-core:run --args="--seed 2026 --world 8192 --out plan.png --verify"
```

Details und Startwerte: [docs/phase-1-planer.md](docs/phase-1-planer.md).

## Bauen

Benötigt JDK 25. Der Gradle-Wrapper lädt Gradle 9.8.2.

```sh
./gradlew build
```

## Lizenz

[PolyForm Noncommercial 1.0.0](LICENSE) mit Zusatzerlaubnissen (Serverbetrieb, API-Nutzung durch Erweiterungen). Source-available, nicht Open Source im Sinne der OSI. Die Zusatzerlaubnisse sind ohne juristische Prüfung formuliert.

Offizielle Downloads gibt es nur auf den vom Autor benannten Seiten. Jede Veröffentlichung enthält Prüfsummen.
