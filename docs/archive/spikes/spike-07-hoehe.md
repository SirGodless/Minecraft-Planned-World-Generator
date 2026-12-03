# Spike 7: Chunk-Rechenzeit bei 4.064 statt 384 Blöcken Höhe

**Status:** beantwortet als Größenordnung. Die Zeit pro Chunk steigt etwa proportional zur Höhe, mit dem Gelände dieses Tests je nach Messart auf das 6- bis 12-Fache.

## Frage

Wie stark steigt die Chunk-Rechenzeit bei 4.064 statt 384 Blöcken Höhe?

## Aufbau

- Eigener Dimensionstyp `plannedworld:overworld_tall` (min_y -2032, Höhe 4064, das Maximum nach Mojangs Prüfung `min_y + height <= 2032`),
  eigene Noise Settings `plannedworld:overworld_tall` und Preset `plannedworld:planned_tall`. Alles andere wie im Preset `planned`.
- Dichtefunktion `terrain_tall`: wie `terrain`, nur mit einem Y-Gradienten über -2032 bis 2032. Sie ist bewusst einfach (Rasterzugriff, Subtraktion, Clamp).
- Messung im Selbsttest (`-Pspike -PspikeTiming`): 64 Chunks Aufwärmlauf, dann 16 × 16 = 256 frische Chunks nacheinander, erst bis `TERRAIN`, dann bis `FULL`.
  Gemessen wird die Wartezeit des Aufrufers. Maschine: Container mit 4 Kernen, Standard-JVM von Loom.

## Ergebnis (Millisekunden pro Chunk)

Der Selbsttest läuft in einem eigenen Thread. Im ersten Aufbau lief er im Server-Tick, dort hat der Watchdog die hohe Welt nach 60 Sekunden abgebrochen
(`A single server tick took 60.00 seconds`). Das ist an sich schon ein Hinweis auf den Aufwand.

| Messart | Höhe | bis TERRAIN | danach bis FULL | gesamt |
| --- | --- | --- | --- | --- |
| im Tick (3 Läufe) | 384 | 10,1 bis 10,3 | 9,8 bis 10,7 | 20,1 bis 20,8 |
| im Thread (2 Läufe) | 384 | 17,8 bis 18,1 | 20,4 bis 23,2 | 38,1 bis 41,3 |
| im Thread (2 Läufe) | 4.064 | 153,3 bis 159,3 | 106,8 bis 108,6 | 260,1 bis 267,9 |

- **Gleiche Messart verglichen (Thread):** TERRAIN etwa 8,5- bis 9-fach, FULL-Anteil etwa 4,6- bis 5,3-fach, gesamt etwa 6,3- bis 7-fach.
- Der Thread-Aufbau enthält eine feste Übergabe-Zeit von rund 20 ms pro Chunk (Vergleich der beiden 384er-Zeilen). Zieht man sie vom Gesamtwert ab,
  liegt der Faktor bei etwa (264 - 20) / 20 ≈ 12. Das ist eine Schätzung unter der Annahme, dass die Übergabe-Zeit gleich bleibt, und nicht gemessen.
- Die Höhe wächst um den Faktor 10,6. **Die Rechenzeit pro Chunk wächst also ungefähr proportional zur Höhe.**

## Nachtrag: mit dem eigenen Chunk-Generator

Der eigene Generator (`PlannedChunkGenerator`) füllt das Gelände direkt aus dem Plan und ersetzt ganz mit Stein gefüllte Abschnitte auf einmal. Gleicher Messaufbau (Thread, 256 Chunks, 2 Läufe je Höhe):

| Höhe | bis TERRAIN | danach bis FULL | gesamt | vorher (Vanilla-Noise-Generator) |
| --- | --- | --- | --- | --- |
| 384 | 7,0 bis 10,2 | 16,3 bis 16,5 | 23,5 bis 26,5 | 38,1 bis 41,3 |
| 4.064 | 34,5 bis 41,0 | 48,7 bis 49,9 | 83,2 bis 90,9 | 260,1 bis 267,9 |

Der Höhenfaktor sinkt von etwa 6,5 auf etwa 3,5. Den größten Teil der verbleibenden Zeit bei 4.064 Blöcken verursacht die Phase nach dem Gelände (Licht und Features, rund 49 ms),
nicht das Gelände selbst. Das ist nicht weiter aufgeschlüsselt. Die Messung nutzt weiterhin Testdaten und sehr einfache Oberflächenregeln.

## Grenzen

1. **Einfache Dichtefunktion.** Echtes Gelände mit Rauschen und Höhlen kostet pro Zelle mehr. Der Höhenfaktor dürfte dort eher größer als kleiner werden. Nicht gemessen.
2. **Sequentiell, 4 Kerne, ein Test-Gelände.** Echter Betrieb erzeugt Chunks parallel auf Worker-Threads. Der absolute Wert sagt wenig, das Verhältnis ist die Aussage.
3. **Nicht aufgeschlüsselt**, welcher Teil in der Höhe steckt: Dichtezellen, Oberflächenregeln (laufen pro Spalte von oben nach unten), Lichtberechnung, Chunk-Abschnitte (254 statt 24), Speichern.
4. **Nicht gemessen:** Speichergröße der Chunk-Daten, Dateigröße der Welt, Netzwerkverkehr für die Spieler, Client-Leistung.
5. **Keine Abkürzung für leere Bereiche in den Daten.** Ein Versuch, weite Bereiche über und unter dem Gelände per `range_choice` als konstant zu beantworten, wurde nicht gemacht.
   Bei dieser einfachen Funktion wäre der Gewinn gering, weil der Aufwand in den Schleifen über Zellen und Blöcke liegt, nicht in der Funktion.

## Folgen für die Mod

- Der Höhenbereich bleibt konfigurierbar und standardmäßig klein (Vanilla: -64 bis 320). Die Mod darf keine Höhe im Code fest verdrahten (Spec).
- Wer 4.064 Blöcke will, zahlt ungefähr das 6- bis 12-Fache der Zeit pro Chunk. Das gehört in die Warnung des Erstellen-Bildschirms (Phase 6) und in die Doku.
- Die Planabfrage darf nicht pro Y-Ebene teuer sein. Die 2D-Funktion (`domainAxes = X und Z`) ist dafür richtig.
