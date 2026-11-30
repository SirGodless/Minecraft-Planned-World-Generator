# Spike 5: RAM und Zeit des Backens bei 8192 × 8192 Zellen

**Status:** beantwortet als **Größenordnung mit Stellvertreter-Lasten**. Das echte Backen (Phase 2) gibt es noch nicht, die Zahlen sind eine Untergrenze.

## Frage

Wie viel RAM und Zeit braucht das Backen bei 8192 × 8192 Zellen im Singleplayer-JVM?

## Methode

`BakeBenchmark` (`planner-core/.../planner/bench/`) führt auf einem N × N Raster Arbeit derselben Art aus, die Stufe B voraussichtlich macht:

1. Rauschen für die Höhe (4 Oktaven, parallel)
2. Höhen sortieren (Zählsortierung auf 16 Bit)
3. Abflussrichtung nach steilstem Abstieg (D8, parallel)
4. Abflussmenge entlang der Sortierung von oben nach unten (sequentiell)
5. Glättung in zwei Durchläufen als Ersatz für die Geländeformung (parallel)

Senken werden nicht gefüllt, Flüsse und Straßen nicht als Vektoren behandelt, es gibt keine Pfadsuche und keine Kachel-Ein- und -Ausgabe.
Maschine: Container mit 4 Kernen. Jeder Wert ist ein einzelner Lauf, die JIT-Aufwärmzeit ist enthalten.

```sh
./gradlew :planner-core:compileJava
java -Xmx6g -cp planner-core/build/classes/java/main io.github.sirgodless.plannedworld.planner.bench.BakeBenchmark 8192
```

## Ergebnis

| Zellen pro Seite | Zellen | Zeit gesamt | belegter Heap nach Phase 4 | Bytes pro Zelle |
| --- | --- | --- | --- | --- |
| 2.048 | 4,2 Mio. | 0,6 s | 112 MB | 26,7 |
| 4.096 | 16,8 Mio. | 1,4 s | 395 MB | 23,5 |
| 8.192 | 67,1 Mio. | 5,2 s | 838 MB (lebende Daten) | 12,5 |
| 16.384 | 268,4 Mio. | 23,4 s | 3.365 MB | 13,1 |

(Bei den kleinen Rastern ist der gemessene Heap größer als der Datenbedarf, weil nicht eingesammelter Müll mitgezählt wird. Maßgeblich sind die großen Raster.)

- **Speicherbedarf der lebenden Daten:** etwa **13 Byte pro Zelle** (Höhe `float` 4, Sortierindex `int` 4, Richtung `byte` 1, Abflussmenge `int` 4). Das passt zur Rechnung (871 MB bei 8192).
- **Mindest-Heap bei 8192 × 8192:** Mit `-Xmx1g` läuft der Test durch, mit `-Xmx768m` bricht er mit `OutOfMemoryError` ab. Es sind also rund 1 GB.
- **Zeit:** Pro Verdopplung der Seitenlänge (4-fache Zellenzahl) wächst die Zeit um etwa das 2,4- bis 4,5-Fache. Die Phase "Abflussmenge" wächst am stärksten (Cache-Fehlzugriffe).
  Bei 16.384 dauert sie 10,4 s von 23,4 s.
- **Detailliert (8192 × 8192) liegt damit deutlich unter einer halben Minute**, aber nur für diese Stellvertreter-Lasten.

## Einordnung gegen die Spec

- Die Spec schätzt "Backen braucht zusätzlich etwa 1 bis 2 GB RAM". Für die Stellvertreter-Last bei 8192² passt das (0,84 GB Arbeitsdaten plus 0,4 GB fertiger Plan).
  Bei 16.384² sind es dagegen rund 3,4 GB Arbeitsdaten plus 1,6 GB Plan.
- Im Singleplayer teilt sich das mit dem Spiel. Wie viel Heap das Spiel im Launcher bekommt und wie viel es selbst braucht, ist **nicht geprüft**. Bei 16.384² (3,4 GB Arbeitsdaten) wird wohl mehr zugewiesener Heap nötig, bei 8.192² (1 GB) kommt es auf die Einstellung an.
- 65.536 × 65.536 Zellen sind 4,3 Mrd. und passen in kein Java-Array (Grenze rund 2,1 Mrd. Elemente). Der Benchmark verweigert das ausdrücklich. Kacheln sind wie in der Spec vorgesehen nötig.

## Grenzen

1. **Nicht das echte Backen.** Es fehlen Gewässer-Vektoren, Straßen-Pfadsuche (A* auf Kostenflächen, kann bei 8192² dominieren), Brücken, Kachelschreiben auf Platte, Fortschrittsanzeige, Parallelität zum Spiel.
2. **Einzelne Läufe, eine Maschine.** Die Spec verlangt Werte vom Zielsystem. Dafür braucht es die Messung auf dem Rechner der Spieler, zum Beispiel über den Anschluss deines PCs oder eine Ausgabe im Erstellen-Bildschirm.
3. **Heap-Zahlen sind belegter Heap**, nicht der exakte Spitzenwert. Der Mindest-Heap (1 GB) ist über das Abbrechen bei weniger Heap belegt.
4. **Nicht gemessen:** Platzbedarf auf der Platte, Lesezeit der Kacheln beim Laden, Speicher im Spiel während des Betriebs.

## Folgen für die Mod

- Kachel-Aufbau und `long`-Indizes von Anfang an einplanen (Spec). Als Richtwert zählen 13 Byte pro Zelle Arbeitsspeicher plus 6 Byte pro Zelle fertiger Plan.
- Die Schätzung im Erstellen-Bildschirm (Phase 6) sollte aus einer Rechnung wie dieser kommen und auf dem Zielsystem gegengeprüft werden.
- Phase 2 soll die Messung mit dem echten Backen wiederholen und diese Werte ersetzen.
