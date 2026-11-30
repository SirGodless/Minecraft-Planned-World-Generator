# Vanilla-Probe

Prüft, ob ein Server einen Client durchlässt, der nur das Vanilla-Protokoll spricht (Spike 8).

```sh
export JAVA_HOME=/pfad/zu/jdk25
tools/vanilla-probe/run_probe.sh plain     # erwartet: Beitritt OK
tools/vanilla-probe/run_probe.sh control   # Positivkontrolle: erwartet Abweisung
```

Voraussetzungen: `mod/run/eula.txt` mit `eula=true`, `mod/run/server.properties` mit `online-mode=false`, `white-list=false`, `level-type=plannedworld\:planned`.
Der Client ist kein vollständiger Minecraft-Client. Er zählt Chunk-Pakete und liest sie nicht. Die Paket-IDs gelten für 26.3 und sind bei einer neuen Version neu zu bestimmen.
