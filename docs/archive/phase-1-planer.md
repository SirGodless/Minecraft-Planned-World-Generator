# Phase 1: Planer Stufe A

**Status:** Abnahme erfüllt. Ein Seed erzeugt eine Karte als PNG, zwei Läufe sind identisch (Plan-Prüfsumme und PNG-Bytes), 35 Unit-Tests sind grün.
Der Planer liegt in `planner-core` und ist reines Java ohne Minecraft-Abhängigkeit.

## Bedienen

```sh
export JAVA_HOME=/pfad/zu/jdk25
./gradlew :planner-core:run --args="--seed 2026 --world 8192 --out plan.png --verify"
```

| Argument | Bedeutung | Standard |
| --- | --- | --- |
| `--seed N` | Seed | 1 |
| `--world N` | Weltgröße in Blöcken | 8192 |
| `--size N` | Zellen pro Seite (Stufe A) | 2048 |
| `--scale X` | Terrain-Maßstab | 1.0 |
| `--spacing N` | Siedlungsabstand in Blöcken. Die Anzahl der Siedlungen wächst ungefähr mit 1 / Abstand² (halber Abstand: viermal so viele) | 2500 |
| `--river-source N` | Einzugsgebiet, ab dem ein Fluss beginnt (Blöcke²) | 50000 |
| `--lake-depth N`, `--lake-area N` | Mindesttiefe und Mindestfläche eines Sees (Grundwerte, werden durch `--lakes` skaliert) | 3.5, 8000 |
| `--lakes X` | Menge der Seen: 0 = keine, 1 = Grundwerte, mehr = mehr Seen (Mindesttiefe und -fläche werden durch X geteilt) | 0.4 |
| `--rivers X` | Dichte der Flüsse: 0 = keine, 1 = Grundwert, mehr = mehr Flüsse (Quellfläche durch X) | 1.0 |
| `--water X` | setzt `--lakes` und `--rivers` gemeinsam | aus |
| `--bridge-cost B,D` | feste Kosten je Querung (Blockäquivalente) und Mindestabstand zwischen zwei Querungen einer Straße (Blöcke) | 200, 200 |
| `--continents G,D,I` | Landmasse: Kontinentgröße in Blöcken, Kontinentdichte (0 bis 1), Inseldichte (0 bis 1) | 5200, 1.0, 1.0 |
| `--sheet A,B,C` | Kontaktbogen: mehrere Seeds nebeneinander in einem Bild | aus |
| `--crop X,Y,S` | Bildausschnitt in Pixeln (zum Heranzoomen) | aus |
| `--pixels N` | Bildgröße (0 = eine Zelle je Pixel) | 0 |
| `--verify` | Plan ein zweites Mal rechnen und Prüfsumme und PNG vergleichen | aus |

Die Ausgabe nennt je Schritt die Zeit, die Plan-Prüfsumme und Kennzahlen (Meer, Seen, Flüsse, Siedlungen, Straßen, Querungen).

## Aufbau

`Planner.plan(PlanConfig)` führt fünf Schritte aus. Das Ergebnis ist ein unveränderlicher `Plan` aus Rastern und Vektoren.

| Schritt | Klasse | Inhalt |
| --- | --- | --- |
| 1 | `TerrainStage` | Höhen und Landmaske: Kontinente und Inseln aus zwei Zufallsrastern, Küsten (Rauschen), Meer am Weltrand, Hügel, Gebirgszüge (gratiges Rauschen, nur im Landesinneren) |
| 2a | `ClimateStage` | Temperatur (Breitengrad als periodische Dreieckswelle, Höhenabnahme) und Niederschlag (Wind von Westen, Regenschatten hinter Bergen, Breitengradanteil) |
| 2b | `HydrologyStage` | Senken füllen (Priority-Flood nach Barnes), Abfluss und Einzugsgebiet (gewichtet mit Niederschlag), Seen, Flüsse als Linien mit Breite und Wasserhöhe |
| 3 | `ClimateStage`, `BiomeTable` | Feuchte = Niederschlag plus Wassernähe, danach Biom nach einer Regeltabelle (Vanilla-IDs als Zeichenketten) |
| 4 | `SettlementStage` | Siedlungsplätze nach Eignung (eben, nah am Wasser, fruchtbar, mäßig hoch), gierige Auswahl mit Mindestabstand |
| 5 | `RoadStage` | Straßen per A* auf einer Kostenfläche, Querungsknoten (Furt, einfache Brücke, Bogenbrücke) |

**Kontinente und Inseln.** Die Landmasse ist kein einzelnes Rauschfeld mehr. Ein grobes Zufallsraster setzt pro Feld keinen oder einen Kontinent mit eigener Lage, Größe und verwirbeltem Umriss,
ein feineres Raster setzt Inseln (klein, oft in Gruppen). Es werden nur die 3 × 3 Nachbarfelder geprüft: Das skaliert mit der Weltgröße und ist pro Ort unabhängig von Reihenfolge und Threads.
Jeder Seed bekommt eigene Kennwerte (Kontinentradius 75 bis 135 %, Kontinentdichte 65 bis 135 %, Inselmenge 30 bis 130 % des Standards). Dadurch ist eine Welt ein Archipel, die nächste
eine große Landmasse mit Meerengen. Der Radius ist auf 17 % der Weltgröße begrenzt, damit in kleinen Welten mehrere Kontinente nebeneinander passen (das heißt: bei Weltgröße 8192 wirkt ein
größerer Terrain-Maßstab nicht mehr auf die Kontinentgröße). Kontinente nahe am Weltrand werden kleiner, bis sie hineinpassen, oder entfallen, statt vom Randabfall gerade abgeschnitten zu werden.

**Küstenform.** Der Rand der Welt ist ein abgerundetes Quadrat (Superellipse, Exponent 2,4) mit verwirbelter Küstenlinie. Das Rauschen bestimmt, wo Land liegt, die Küste folgt nicht den Kanten der Welt.
Der erste Entwurf nutzte den Abstand zum quadratischen Rand und erzeugte rechteckige Kontinente mit geraden Küsten. Das ist behoben. Mit den Startwerten liegt der Meeresanteil bei etwa 50 bis 60 %.

**Flussform (`RiverShaper`).** Der Rasterpfad eines Flusses (D8) hat Treppenstufen und 45-Grad-Knicke. Er wird deshalb geformt: gleitend geglättet, gleichmäßig neu abgetastet,
die Breite weich gemacht und seitlich ausgelenkt (Mäander). Die Wellenlänge beträgt etwa das 11-Fache der Flussbreite, die Auslenkung bis zu 3,5 Breiten, begrenzt auf 6 Zellen.
Die Auslenkung ist bei geringem Gefälle stärker (flach mäandriert ein Fluss mehr als im Steilhang) und schwindet zu Anfang und Ende. Sie kommt aus einem ortsabhängigen Rauschfeld,
damit sich Flüsse an Zusammenflüssen nicht voneinander entfernen. Punkte bleiben auf Land und laufen nicht bergauf, sonst wird die Auslenkung verkleinert.
Zuflüsse rasten an der Linie ihres Zielflusses ein (Breite und Wasserhöhe werden dort übernommen).

**Die geformten Linien sind die einzige Quelle.** Flusszellen, Breite, Wassernähe, Siedlungsplätze, Straßenkosten und Querungsknoten werden aus ihnen abgeleitet. Eine frühere Fassung leitete das
aus dem ungeformten Rasterpfad ab: Die Uferstreifen lagen daneben, und Querungen konnten neben dem gezeichneten Fluss liegen. Das ist behoben und durch Tests abgesichert.

**Biomgrenzen.** Vor der Einteilung bekommen Temperatur und Feuchte etwas Rauschen, damit Grenzen nicht glatten Konturen folgen. Der Uferstreifen (Wassernähe) ist auf etwa 70 Blöcke Abklingstrecke verschmälert.

**Straßenquerungen aus der fertigen Linie.** Fast gerade Straßen bekommen einen sanften Bogen (erst zur gewürfelten Seite, bei Wasser oder zusätzlicher Querung zur anderen, mit kleiner werdender Amplitude).
Die Querungsknoten werden erst danach aus der fertigen Straßenlinie abgeleitet (jede zusammenhängende Strecke auf Flusszellen, Lücken bis 1,5 Zellen am Ufer zählen nicht als zweite Querung).
So passen Knoten, Linie und Fluss zusammen, und auch Straßen mit Querung sind nie schnurgerade. Ein Bogen wird nur akzeptiert, wenn er kein Wasser berührt und die Zahl der Flussquerungen gleich bleibt.

**Klimagrenzen.** Der Breitengrad wird großräumig verwirbelt (Amplitude 0,6 Zonenlängen, Wellenlänge 0,5 Zonenlängen). Ohne das lief die Schneegrenze als schnurgerade waagerechte Linie über einen ganzen Kontinent.

**Zeichnen.** Das Bild wird in doppelter Auflösung gezeichnet und gemittelt (rein ganzzahlig), damit Linien weiche Kanten haben und das PNG trotzdem deterministisch bleibt.

**Flüsse auf Ebenen.** Beim Füllen von Senken steigt die Höhe pro Schritt minimal an, mit einer kleinen zellabhängigen Neigung. Ohne sie liefen Flüsse auf ebenen Flächen als gerade Treppenlinien.

**Der Zirkel zwischen Wasser und Biomen** (Spec: "kein Fluss durch eine trockene Wüste") ist so gelöst: Flüsse entstehen aus dem Niederschlag. Danach erhöht die Nähe zu Wasser die Feuchte.
Ein Test prüft, dass an keinem Fluss eine Wüste liegt.

**Brücken.** Die Pfadsuche gibt jeder Flusszelle Zusatzkosten von `bridgeCostFactor × Flussbreite` (8 Blöcke je Block Breite). Straßen suchen dadurch schmale Stellen und bündeln sich an wenigen Querungen.
Dazu kommt ein fester Betrag (`bridgeBaseCost`, 200) beim Betreten eines Flusses. Straßen queren dadurch seltener und suchen Stellen, an denen eine Querung reicht. Liegen zwei Querungen einer Straße näher als `minCrossingDistance` (200 Blöcke) beieinander, werden die betroffenen Flusszellen zusätzlich verteuert und die Straße neu gesucht (höchstens drei Durchläufe, der beste Pfad gewinnt). Unvermeidbare Doppelquerungen bleiben.
Bereits gebaute Straßen kosten nur 35 %. Aus jeder zusammenhängenden Flussstrecke auf einem Pfad entsteht ein Querungsknoten mit Position, Richtung, Spannweite, Deckhöhe und Typ.
Das Bauen der Brücken gehört in Phase 4.

**Determinismus.** Rauschen und Hash sind eigene Funktionen (SplitMix64, Gradientenrauschen). Es gibt kein `java.util.Random` und kein `Math.sin/pow/exp`, nur IEEE-Grundrechenarten und `StrictMath`.
Der Priority-Flood-Heap ordnet bei Gleichstand nach Zellindex. Parallel laufen nur Schritte, die pro Zelle unabhängig sind.
Geprüft: Dieselbe Prüfsumme im Interpreter (`-Xint`), mit nur dem C1-Compiler, mit einem Thread und mit anderem Garbage Collector. Nur auf x86-64 getestet, andere Architekturen nicht.

## Startwerte (Maßstab 1,0)

Das ist die offene Entscheidung der Spec ("Zahlen bei Maßstab 1,0"). Alle Werte stehen in `PlanConfig.defaults` und sind Vorschläge zum Korrigieren am Viewer.

| Größe | Startwert |
| --- | --- |
| Meeresspiegel, höchste Höhe | Y 63, Y 320 |
| Kontinentgröße (Durchmesser, Radius höchstens 17 % der Welt), Gebirgszüge, Hügel | 5.200, 900, 260 Blöcke |
| Kontinentdichte, Inseldichte | 1,0 und 1,0 (je Seed zufällig skaliert) |
| Gebirgshöhe über dem Land | 150 Blöcke |
| Klimazone (Äquator bis Pol) | 6.000 Blöcke |
| Übergang zum Meer am Weltrand | 7 % der Weltgröße, höchstens 1.500 Blöcke |
| Fluss: Quelle ab Einzugsgebiet | 50.000 Blöcke² (gewichtet) |
| Fluss: Breite | 6 bis 48 Blöcke (Mindestbreite gilt auch bei kleinem Maßstab) |
| Mäander: Auslenkung, Wellenlänge | 3,5 und 11 Flussbreiten |
| See: Mindesttiefe, Mindestfläche | 3,5 Blöcke, 8.000 Blöcke², geteilt durch `lakeAmount` (Standard 0,4: weniger und kleinere Seen) |
| Flussdichte | `riverDensity` 1,0 (Quellfläche geteilt durch den Wert) |
| Querung: Grundkosten, Mindestabstand | 200 Blockäquivalente, 200 Blöcke |
| Siedlungsabstand | 2.500 Blöcke (unabhängig vom Maßstab), sehr dünn besiedelt: in einer 16384er-Welt 7 bis 14 Siedlungen, auf kleinen Inseln höchstens eine. Zum Vergleich: 640 Blöcke gibt etwa 110 bis 150 Siedlungen, 400 Blöcke etwa doppelt so viele (Welt 8192, Summe über 8 Seeds: 400 gibt 397, 640 gibt 193) |
| größte Hangneigung am Siedlungsplatz | 0,22 (Anstieg je Block) |
| Straßenbreite, größte Steigung | 5 Blöcke, 0,55 |
| Furt, einfache Brücke | bis 10 Blöcke Spannweite, bis 48 Blöcke, darüber Bogenbrücke |

Der Terrain-Maßstab skaliert Kontinente, Gebirge, Hügel, Klimazonen, Flussbreite und Quellfläche. Straßen, Brücken und Siedlungsabstand skaliert er nicht (Spec).

## Ergebnis

Gemessen im Container (4 Kerne), 2048 × 2048 Zellen, Welt 8192 Blöcke:

| | Wert |
| --- | --- |
| Zeit gesamt | rund 3,5 bis 4,6 s (Höhen 0,6 s, Klima 0,3 s, Hydrologie 0,8 s, Biome 0,4 s, Siedlungen 0,3 s, Straßen 1,0 s) |
| Speicher | höchstens rund 320 MB Heap (bei 288 MB bricht es ab). Der fertige Plan hält etwa 60 MB |
| Meeresanteil (Seeds 1 bis 12) | Welt 4096: 59 bis 81 %, Welt 8192: 62 bis 78 %, Welt 16384: 60 bis 79 %, Welt 32768: 47 bis 69 % |
| Beispiel Seed 2026, Welt 8192 | Meer 65,9 %, 21 Seen, 51 Flüsse (18,5 km), 62 Siedlungen (nach Halbierung etwa 30), Straßen und Querungen entsprechend weniger |
| Welt 16384 (doppelte Größe), Seeds 2, 5, 11, 15 | 4,6 bis 5,3 s, Meer 59,5 bis 66,4 %, 112 bis 150 Siedlungen, 138 bis 186 Straßen, 120 bis 152 Querungen, 211 bis 262 Flüsse |

Damit trägt Stufe A "schnell, mit Neu-Würfeln im Erstellen-Bildschirm" (Spec): Ein Neu-Würfeln dauert ein paar Sekunden.

## Tests (`planner-core/src/test`)

55 Tests, laufen in wenigen Sekunden (Testplan: Seed 5, Welt 8192, 256 × 256 Zellen):

- **Determinismus:** gleiche Prüfsumme und gleiche PNG-Bytes bei gleichem Seed, andere bei anderem Seed, fester Referenzwert für Seed 5 (`ReferenceValues`), parallele Abfragen liefern dieselben Antworten.
- **Gelände:** Weltrand ist Meer, Land liegt über und Meer unter dem Meeresspiegel.
- **Hydrologie:** Flüsse fließen abwärts und enden in Meer, See oder anderem Fluss, Breiten halten Mindest- und Höchstbreite, Seeboden liegt unter dem Wasser.
- **Biome:** gültige Indizes, Meer hat Meerbiome, keine Wüste an Flüssen.
- **Siedlungen:** nicht im Wasser, Mindestabstand (auch bei anderem Maßstab), mäßige Hangneigung.
- **Straßen:** nie im Wasser, verbinden die Siedlungen einer Landmasse (mindestens 90 %).
- **Querungen:** liegen an einem Fluss, Typ passt zur Spannweite, Deck nicht unter dem Gelände.
- **Flussform:** keine scharfen Knicke (höchstens 50 Grad je Punkt), keine abrupten Breitensprünge, lange Flüsse winden sich (mittlere Krümmung mindestens 1,05), Zuflüsse münden in die Linie ihres Zielflusses, Flussraster und Querungen liegen auf den gezeichneten Linien, Flusspunkte liegen auf Land.
- **Landmassen:** Seeds liefern unterschiedlich viele Landmassen (mindestens 5 verschiedene Anzahlen bei 16 Seeds, mehrere Inseln und Kontinente), der Landanteil schwankt (mindestens 15 Prozentpunkte), in großen Welten liegt Land in mindestens 3 von 4 Vierteln, eine Welt ohne Kontinente und Inseln ist reines Meer und stürzt nicht ab, höhere Dichte ergibt mehr Land.
- **Straßen:** nie schnurgerade zwischen zwei Dörfern (größte Abweichung von der Luftlinie mindestens 2 %), keine scharfen Knicke.
- **Maßstab, Größe:** anderer Maßstab ergibt eine andere Landschaft, Mindestbreiten bleiben, andere Weltgrößen funktionieren.

## Wassermenge und Querungen (Planformat 9)

Messung vorher/nachher (Welt 16384, Raster 1024, sechs Seeds, Anteil im Land): Seen 3,2 bis 6,4 % (71 bis 106 Seen) vorher, 1,0 bis 3,4 % (16 bis 28 Seen) nachher. Flüsse 1,7 bis 2,4 %, abgeschlossenes Meer unter 0,5 %.
Seen waren der Haupthebel, Küstenbuchten tragen kaum bei. Einen eigenen Regler für das Küstenrauschen gibt es deshalb nicht.
Querungen (Seeds 3, 17, 19, 22): 167 vorher, 128 nachher. Querungspaare unter 200 Blöcken: 8 vorher, 5 nachher. Ganz verschwinden sie nicht (Flussschleifen, Zuflüsse dicht beieinander).

## Grenzen und offene Punkte

1. **Landschaft noch einfach.** Das Gelände nutzt nur Rauschen ohne Erosion, Täler und Hänge sind nicht an die Flüsse angepasst. Das macht Stufe B (Phase 2 und 3).
2. **Flüsse mäandrieren, aber ohne Nebenflüsse und Bäche.** Sie sind geformte Linien, das Gelände ist noch nicht an sie angepasst (kein Tal, kein Bett). Das kommt in Stufe B. Zuflüsse laufen auf einem Rasterpfad und werden danach nur geformt, nicht neu geplant.
3. **Straßenform.** Die Kostenfläche hat eine großflächige Variation (Bodenbeschaffenheit), dazu bekommen fast gerade Straßen einen sanften Bogen. Die mittlere Krümmung (Weglänge zu Luftlinie) liegt bei etwa 1,2 bis 1,4. Auf sechs Seeds der Welt 16384 blieb bei fünf keine, bei einem eine Straße nahezu gerade (Bogen auf beiden Seiten durch Wasser oder zusätzliche Querung blockiert).
4. **Nur Hauptstraßen und einfache Nebenstraßen.** Lokale Wege gehören zu Stufe B. Straßen, die dieselbe Strecke teilen, werden noch nicht zusammengeführt.
5. **Biome ohne Übergänge.** Es gibt Strand, aber keine Ufer- oder Randbiome. Die Wassernähe erzeugt in warmen Zonen dunkelgrüne Ringe um Gewässer (Dschungel in der Savanne). Tuning-Punkt am Viewer.
6. **Meeresanteil im Schnitt hoch.** Mit den Startwerten sind es im Mittel etwa 65 % Meer. Mehr Land geht über Kontinentdichte und Inseldichte (`--continents`).
7. **Kleines Relief.** Mit den Startwerten liegen Gebirge nur in einigen Regionen. Gebirgshöhe und Anteil sind Stellschrauben.
8. **Nicht getestet:** Weltgrößen über 16.384 Blöcke, Maßstäbe unter 0,25 und über 4,0, andere CPU-Architekturen, Werte im Zusammenspiel mit dem Mod (Phase 3).
9. **Nur eine Welt-Kachel.** Stufe A liegt in einem Stück im Speicher (2048² Zellen). Kacheln brauchen erst Stufe B.
10. **Straßenglättung** hält Wasserzellen frei, kann aber auf Hängen Ecken abschneiden, die steiler sind als die Höchststeigung. Die Steigung ist nur auf den Rasterzellen erzwungen.
