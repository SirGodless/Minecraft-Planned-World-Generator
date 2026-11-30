# Planned World Generator

Fabric-Mod für Minecraft Java 26.x. Ersetzt den Weltgenerator durch einen, der zuerst Flüsse, Siedlungen und Straßen plant und das Gelände danach um diese Features formt.

**Status:** Phase 0 (Setup und Spikes). Noch nichts spielbar.

## Aufbau

| Modul | Inhalt |
| --- | --- |
| `planner-core` | Der Weltplan. Reines Java, keine Minecraft-Abhängigkeit. Läuft per Kommandozeile, ist unit-testbar. |
| `mod` | Die Fabric-Mod. Bindet `planner-core` ein und verbindet den Plan mit der Weltgenerierung. |
| `docs` | Spec, Spike-Ergebnisse und Entscheidungen. |

## Bauen

Benötigt JDK 25. Der Gradle-Wrapper lädt Gradle 9.8.2.

```sh
./gradlew build
```

## Lizenz

[PolyForm Noncommercial 1.0.0](LICENSE) mit Zusatzerlaubnissen (Serverbetrieb, API-Nutzung durch Erweiterungen). Source-available, nicht Open Source im Sinne der OSI. Die Zusatzerlaubnisse sind ohne juristische Prüfung formuliert.

Offizielle Downloads gibt es nur auf den vom Autor benannten Seiten. Jede Veröffentlichung enthält Prüfsummen.
