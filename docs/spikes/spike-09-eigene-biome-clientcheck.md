# Spike 9 (Meilenstein 0): Eigene Biome, Vanilla-Client, Checkliste für Distant Horizons und Shader

**Status:** beantwortet. Server und Protokoll im Container, echter Client am Rechner des Repo-Besitzers (Abschnitt "Ergebnis am echten Client"). Offen sind nur die dort genannten Lücken.

## Fragen

1. Akzeptiert ein Vanilla-Client ein eigenes Biom aus unserem Datenpaket (Registry-Synchronisierung)?
2. Landet das eigene Biom wirklich in den Chunks, die unser `PlannedChunkGenerator` erzeugt?
3. Beitritt, Spawn und Chunk-Übertragung mit dem eigenen Biom.

## Aufbau

- Neues Biom `plannedworld:test_meadow` als Datei `data/plannedworld/worldgen/biome/test_meadow.json`: Kopie von `minecraft:plains` mit
  rosa Gras (`#ff69b4`), Laub (`#ff1493`) und Wasser (`#ff00ff`), damit es auf einem Bild sofort auffällt.
- Es steht in der Biomliste der Presets `planned` und `planned_tall`. Die Biom-Quelle liefert es dort, wo der Plan `minecraft:plains` sagt (Testcode in `PlanBiomeSource`, später zu entfernen).
- Der Dedicated Server (Loom `runServer`) startet mit frischer Welt. `tools/vanilla-probe/vanilla_probe.py` bekam einen optionalen Parameter: Namen, die in den Registry-Paketen der Konfigurationsphase gesucht werden.

## Ergebnis

| Prüfung | Ergebnis |
| --- | --- |
| Server liest das Biom aus dem Datenpaket | **Ja**, Start ohne Fehler (6,7 s) |
| Registry-Paket `minecraft:worldgen/biome` enthält `plannedworld:test_meadow` | **Ja** (der Probe-Client meldet keine bekannten Pakete, also kommt der Eintrag voll) |
| Vanilla-Protokoll-Client tritt bei | **Ja**: 32 Registry-Pakete, Login, 25 Chunk-Pakete, Teleport bestätigt, kein Disconnect |
| Biom in erzeugten Chunks (Regionsdateien, NBT gelesen) | **Ja**: in 144 Sektionen (6 Chunks × 24). Dort, wo der Plan Ebenen sagt. Im untersuchten Gebiet überwiegen Savanne und Dschungel, deshalb nur wenige Chunks |
| Biom über alle Sektionen einer Spalte gleich | **Ja** (2D-Biom aus dem Plan, alle 24 Sektionen) |

Die Chunks mit `minecraft:plains` in den Regionsdateien sind unfertige Rand-Chunks (nur Struktur-Stufen, Standardpalette), keine Fehler.

## Ergebnis am echten Client (Repo-Besitzer, 03.12.2026, Screenshots)

| Test | Ergebnis |
| --- | --- |
| A: unmodifizierter Vanilla-Client (F3: `26.3/vanilla`) auf dem Fabric-Server | **✓** Beitritt, Ebenen rosa (Gras und Laub), Savanne normal |
| C: Iris 1.11.7 + Sodium 0.9.2 + Shader-Paket Complementary Reimagined r5.10 (Fabric Loader 0.20.1) | **✓** Welt lädt, rosa Ebenen sichtbar, kein Absturz |
| B: Distant Horizons, **nur auf dem Client** | **✓** laut Repo-Besitzer. Version nicht notiert, der Screenshot zeigt es nicht |

| Neustart, Welt wieder laden | **✓** sieht gleich aus (Repo-Besitzer) |
| Wasser im eigenen Biom | **✓** magenta (Repo-Besitzer) |
| `planned_tall` (Höhe 4064, `min_y` -2032) mit Iris | **✓** Beitritt, Teleport auf Y 2032, Block gesetzt bei Y 2019, Himmel und Shader normal. Weltordner unter 50 MB |
| Distant Horizons 3.3.4 **auf dem Server** (`SERVER_ONLY`) | **Läuft an, Wirkung offen.** Warnung im Log: `Unknown Chunk Generator detected: PlannedChunkGenerator, Distant Generation May Fail!` (Hinweis: bei Absturz Fernerzeugung abschalten oder `PRE_EXISTING_ONLY`). Die Erzeugungswarteschlange wird angelegt, es gab keinen Absturz. Ob DH über unseren Generator LODs erzeugt, ist nicht belegt: DH ist noch nicht eingestellt |

Nicht getestet: Singleplayer mit Mod, `/locate biome`. Das Log des Repo-Besitzers zeigt Fabric API 0.168.0+26.3 (die Mod baut gegen 0.167.0). Vermutlich liegt eine Jar in `mod/run/mods`. Beides notieren, wenn Fehler auftreten.

Befunde am echten Client (v1, im Entwurf als Anforderungen übernommen): Biom- und Strandgrenzen sind eckig (nächste Rasterzelle), Flüsse sind flach und Wasser läuft an Stufen über.

## Echter Client in der Entwicklungsumgebung: nicht möglich

Ein Versuch mit Xvfb und Software-OpenGL scheiterte. Minecraft 26.3 meldet `Couldn't find matching GLX visual` (OpenGL) und
`Installed Vulkan doesn't implement the VK_KHR_surface extension` (Vulkan). Zusätzlich sind die Asset-Server (`resources.download.minecraft.net`) gesperrt.
Ein Screenshot oder ein echter Join sind hier deshalb nicht möglich. Das bleibt der Test am Rechner des Repo-Besitzers.

## Grenzen

- Der Protokoll-Client liest Chunk-Daten nicht. Das Färben und Rendern ist durch den Test am echten Client belegt (siehe oben).
- Bekannte-Pakete-Verfahren (Known Packs): Ein echter Vanilla-Client meldet seine Vanilla-Pakete. Der Server lässt dann nur Einträge aus bekannten Paketen weg. Unser Biom steht in keinem bekannten Paket und wird voll gesendet. Das folgt aus dem Code und dem Probe-Lauf mit leerer Liste, ein echter Client hat es nicht bestätigt.

## Checkliste für den Test am eigenen Rechner

Vorbereitung (einmal):
1. JDK 25, dieses Repo auf Branch `phase-0-setup`.
2. Mod bauen: `./gradlew :mod:build`. Die Jar liegt in `mod/build/libs/plannedworld-0.1.0-SNAPSHOT.jar`.
3. Dedicated Server: Minecraft 26.3 Server mit Fabric Loader und Fabric API 0.167.0+26.3. Jar nach `mods/`. In `server.properties`:
   `level-type=plannedworld\:planned`, `online-mode=false` (nur für den Test), `white-list=false`, `level-seed=12345`.
   (Alternative ohne eigenen Server: `./gradlew :mod:runServer`, Welt in `mod/run/plan-world`.)

Test A: unmodifizierter Vanilla-Client (ohne Fabric, ohne Mod)
- [ ] Mehrspieler → Server hinzufügen → Beitritt ohne Fehlermeldung.
- [ ] Spieler erscheint am Spawn (in einer Siedlung), kein Fallen ins Wasser.
- [ ] Ebenen sind **rosa** (Gras, Laub, Wasser rosa/magenta). Das bestätigt die Übertragung des eigenen Bioms. Auch Savanne und Dschungel haben die normalen Farben.
- [ ] 5 Minuten laufen, kein Absturz, `logs/latest.log` des Clients ohne `ERROR` zu Registry, Biom oder Chunk.
- [ ] F3: Biom zeigt `plannedworld:test_meadow` auf den Ebenen.

Test B: Distant Horizons (aktuelle Version für 26.3, falls vorhanden; sonst Versionsnummer notieren)
- [ ] Nur auf dem Client installiert: Welt laden, LODs erscheinen in der Ferne (mit Render-Entfernung 128+).
- [ ] Rosa Ebenen auch in den LODs, keine falschen Farben oder fehlende Gebiete.
- [ ] Mit Distant Horizons auch auf dem Server (falls möglich): Fernerzeugung (Distant Generation) läuft ohne Absturz, Log-Auszug bei Fehlern.
- [ ] Notieren: Version von Distant Horizons, Modus der Erzeugung, Fehler im Log.

Test C: Shader (Iris mit einem Shader-Paket nach Wahl, Version notieren)
- [ ] Welt lädt, kein Absturz.
- [ ] Rosa Ebenen sichtbar, kein schwarzes oder fehlendes Gelände, Wasser sichtbar.

Rückmeldung: pro Zeile ✓ oder ✗, bei ✗ der Log-Auszug oder ein Screenshot, dazu die Versionen (Minecraft, Fabric, Iris, Distant Horizons, Shader-Paket).

## Folge für den Entwurf

- Abschnitt 13 (eigene Biome per Datendatei): **bestätigt** (Server, Vanilla-Client).
- Abschnitt 20: Vanilla-Chunk-Format und eigene Biome sind auf Protokoll- und Dateiebene tragfähig. Shader (Iris), Distant Horizons (Client) und das hohe Preset laufen. Distant Horizons mit Server-Fernerzeugung ist offen (Warnung: unbekannter Generator).
