# Spike 8: Rein serverseitig, Vanilla-Clients können beitreten

**Status:** beantwortet für den Protokollweg (Handshake, Login, Konfiguration, Spiel). Ein echter Vanilla-Client mit Oberfläche ist **nicht** getestet.

## Frage

Läuft die Mod rein serverseitig, sodass unmodifizierte Vanilla-Clients beitreten können, solange Erweiterungen nur Vanilla-Blöcke nutzen?

## Was den Beitritt verhindern würde

1. **Fabrics Registry-Sync.** Fabric markiert wenige Registries als `SYNCED`: sound_event, fluid, mob_effect, block, entity_type, item, potion, particle_type.
   Hat eine davon Einträge außerhalb von `minecraft`, weist der Server Clients ohne Fabric ab
   (`RegistrySyncManager.configureClient`). Registries ohne `SYNCED` werden nicht beachtet. Ist die Map leer, wird nichts geprüft.
2. **Vanillas synchronisierte Datenregistries** (`RegistryDataLoader.SYNCHRONIZED_REGISTRIES`): unter anderem Biom, Dimensionstyp, Schadensarten, Verzauberungen.
   Nicht darunter sind `noise_settings`, `density_function`, `structure_set`, `world_preset`, `material_rule`.
3. Eigene Kanäle oder Netzwerkpakete: Die Mod hat keine.

Unsere Registrierungen liegen in `DENSITY_FUNCTION_TYPE`, `STRUCTURE_PLACEMENT` und `BIOME_SOURCE`. Keine davon ist `SYNCED`. Unsere Daten
(Noise Settings, Dichtefunktionen, Struktur-Set, Preset) liegen in nicht synchronisierten Registries. Die Mixins wirken nur in Klassen des Generators.

## Test

`tools/vanilla-probe/vanilla_probe.py` ist ein Client, der **nur das Vanilla-Protokoll** spricht: Er meldet keine Fabric-Kanäle an. Er geht durch Handshake, Login, Konfiguration
(Known Packs, Registry-Daten, Tags) und Spiel, bestätigt Keep-Alive, Teleport und Chunk-Batches und zählt Chunk-Pakete.
`tools/vanilla-probe/run_probe.sh plain|control` startet dazu den Dedicated Server der Mod (Loom `runServer`) und stoppt ihn danach.

| Lauf | Server-Zustand | Ergebnis |
| --- | --- | --- |
| `plain` | Mod unverändert. Fabric-Sync-Map: `null` | **Beitritt OK:** 32 Registry-Pakete, 1 Tag-Paket, Login-Paket, 25 Chunk-Pakete, sauberes Verlassen |
| `control` (Positivkontrolle) | zusätzlich ein Dummy-Soundevent `plannedworld:spike8_control` | **Abgewiesen** in der Konfiguration: "This server requires Fabric Loader and Fabric API installed on your client!", Namespace `plannedworld` |

Die Kontrolle zeigt, dass der Test den Fehlerfall erkennen kann und dass genau ein Eintrag in einer synchronisierten Registry den Beitritt verhindert.
Serverseitig ist Minecraft 26.3 mit Protokoll 777 gelaufen.

## Grenzen

1. **Kein echter Client.** Der Probe-Client zählt Chunk-Pakete, er liest sie nicht. Ein echter Client könnte an Dingen scheitern, die hier nicht geprüft sind
   (Chunk-Daten dekodieren, Rendering, Biom-Farben). Wir senden nur Vanilla-Blöcke und Vanilla-Biome, deshalb ist das Risiko gering, **belegt ist es nicht**.
   Ein manueller Test mit einem unmodifizierten Client bleibt nötig.
2. **Entwicklungsumgebung.** Gelaufen ist der Loom-Dev-Server, nicht eine gepackte Jar auf einem normalen Server.
3. **Der Server braucht Fabric**, die Clients nicht. Im Singleplayer läuft der integrierte Server im Client, dort braucht der Spieler die Mod (und Fabric). Die Regel betrifft nur Dedicated Server und LAN-Hosts mit Mod.
4. **Regel für Erweiterungsmods.** Jeder Eintrag einer Erweiterung in `block`, `item`, `entity_type`, `fluid`, `mob_effect`, `potion`, `sound_event` oder `particle_type`
   verlangt Fabric auf dem Client. Neue Biome, Strukturen und Dichtefunktionen per Daten nicht. Das deckt sich mit der Spec. Das Probe-Werkzeug lässt sich für Erweiterungen wiederverwenden.
5. **Neue Standard-Einstellung in 26.3:** `server.properties` setzt `white-list=true`. Ein neuer Server weist deshalb alle Spieler ab, bis die Whitelist gepflegt oder abgeschaltet ist.
   Das gehört in die Doku für Serverbetreiber. Der Probe-Lauf hat es zuerst als Abweisung gezeigt, es war aber eine Whitelist-Meldung, keine Mod-Eigenschaft.
6. **Chunk-Daten nutzen Vanillas Registries.** Unsere Mixins ändern die Welt, nicht die Pakete. Sobald die Mod eigene Blöcke oder Biome einführt, muss dieser Test wiederholt werden.

## Folgen für die Mod

- Der Multiplayer-Pflichtpunkt der Spec ist auf Protokollebene erfüllt, solange nichts in `SYNCED`-Registries landet.
- Ein CI-Test könnte `tools/vanilla-probe` mit beiden Modi laufen lassen und bei einer Änderung des Ergebnisses von `plain` fehlschlagen.
