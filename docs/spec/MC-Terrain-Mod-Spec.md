# MC-Terrain-Mod: Spec für Claude Code

Nov 30, 2026 · @Joshua

## Ziel

Die Mod ersetzt Minecrafts Weltgenerator durch einen, der zuerst Flüsse, Siedlungen und Straßen plant und das Gelände danach um diese Features formt. Vanilla setzt Strukturen zufällig und ohne Rücksicht auf die Umgebung. Hier soll alles zusammenpassen: Straßen verbinden die Siedlungen, Flüsse folgen dem Gelände, Siedlungen stehen auf geeignetem Grund. Version 1 nutzt Vanilla-Biome und Vanilla-Dörfer. Die Mod muss multiplayer-kompatibel sein.

- Die Welt ist endlich, bis 64.000 x 64.000 Blöcke, in den Weltoptionen einstellbar.
- Der komplette Plan entsteht beim Erstellen der Welt, ähnlich wie bei Azgaars Fantasy Map Generator, mit Vorschau und Neu-Würfeln.
- Oberfläche und Höhlen werden generiert. Höhlen kommen in einer späten Phase.
- Dieses Dokument ist die Planungsgrundlage für Claude Code. Als ungeprüft markierte Annahmen sollen früh getestet werden (Abschnitt Risiken und frühe Spikes).

## Grundprinzipien und Randbedingungen

Sieben Regeln bestimmen die ganze Architektur. Sie gelten für jede Phase.

1. **Plan zuerst, aber mit Grobhöhe vorab.** Für sinnvolle Flüsse und Straßen muss eine grobe Höhenkarte existieren. Danach entstehen Flüsse, Siedlungen und Straßen, und erst dann wird das Gelände um sie herum fein geformt. Dieses Prinzip nutzen auch Genévaux et al. 2013 und Azgaars Generator.
2. **Chunks entstehen parallel und in beliebiger Reihenfolge.** Jede Abfrage an den Plan muss deterministisch, threadsicher und reihenfolgeunabhängig sein. Der Plan wird beim Erstellen komplett berechnet und danach nur noch gelesen.
3. **Kein eigener ChunkGenerator.** Das Fabric-Wiki rät dringend davon ab. Stattdessen: Vanilla-Noise-Generator mit eigenen DensityFunction-Typen in einem eigenen World-Preset. Die Mod ist damit nicht mit Terralith oder Tectonic kombinierbar, das ist gewollt.
4. **Dichtezellen sind grob.** Die Zellgröße ist size\_horizontal x 4 und size\_vertical x 4 Blöcke (Vanilla-Werte in den noise\_settings prüfen). Blockgenaue Dinge wie Straßenbelag, Brücken und Flusswasser gehören in eine eigene Stufe nach der Dichteberechnung.
5. **Die Information steckt in Vektoren, nicht in Pixeln.** Flüsse und Straßen werden als Linien mit Breite gespeichert. Das Feindetail entsteht beim Chunk-Erzeugen aus Rauschen plus Abstand zu diesen Linien.
6. **Logik in Java, wenig JSON.** Minecraft verschiebt Worldgen-Felder zwischen Versionen (siehe Plattform). Eigene Logik hängt deshalb nicht an Vanilla-JSON-Strukturen.
7. **Der Plan ist reines Java ohne Minecraft-Abhängigkeit.** So läuft er per Kommandozeile, ist unit-testbar, rendert PNGs und treibt später die Vorschau im Erstellen-Bildschirm.

Gleicher Seed plus gleiche Einstellungen ergibt dieselbe Welt. Weltgröße und Detailstufe gehören zur Identität der Welt und sind nach dem Erstellen fest.

## Plattform und Version

Ziel ist die aktuelle Minecraft-Java-Version der 26.x-Reihe, Stand 30.11.2026 laut GamingOnLinux ist 26.3 erschienen. Claude Code prüft beim Projektstart die aktuelle Version und die passenden Loader-Versionen selbst.

- **Keine Obfuskation mehr:** 26.1 ist die erste unobfuskierte Version. Es gibt keine Mappings, Mojang-Namen gelten direkt. Mods für 1.21.11 oder älter laufen nicht mit 26.1, auch nicht als Compile-Abhängigkeit.
- **Toolchain (Fabric, Stand März 2026):** Java 25 als Minimum für die Gradle-JVM, Loom 1.15, Gradle 9.4.0, IntelliJ IDEA 2025.3 oder neuer. Das Plugin heißt `net.fabricmc.fabric-loom`, nicht mehr `fabric-loom`. Aktuelle Werte auf docs.fabricmc.net nachsehen.
- **NeoForge:** Versionsnummern haben vier Teile (z.B. 26.1.0.10-beta): drei für die Minecraft-Version, einer für den NeoForge-Release.
- **Worldgen-Änderungen in 26.3:** Felder wie barrier, fluid\_level\_floodedness und fluid\_level\_spread wanderten aus dem noise\_router in ein neues aquifers-Objekt der Noise Settings. Die Registry worldgen/configured\_feature heißt jetzt worldgen/feature. Eigene Logik soll darum nicht an Vanilla-JSON-Layouts hängen.
- **Loader:** Fabric (entschieden). NeoForge ist nicht nötig, solange keine Abhängigkeit von Cubic Reworked entsteht, denn die gibt es nur für NeoForge.
- **Referenzprojekt:** Tectonic (Apollo) verändert Density Functions auch in Java und unterstützt laut Modrinth 1.21.1 und 26.1. Der Quelltext ist als Vorbild nützlich, wird aber nicht kopiert.

## Architektur des Weltplans

&#91;embedded content: Plan-Pipeline · 2 Stufen, 1 Datei, Chunk-Erzeugung\]

Die Weltdatei (hervorgehoben) ist die Schnittstelle: Ab ihr ändert sich nichts mehr, und alle Chunks lesen nur noch aus ihr. Stufe B muss die Ergebnisse von Stufe A einhalten, sonst zeigt die Vorschau eine andere Welt als die fertige.

## Weltgröße und Detailstufe

Beide Werte sind Optionen im Erstellen-Bildschirm und bleiben nach dem Erstellen fest, weil eine andere Auflösung eine andere Karte ergäbe (Flüsse laufen etwas anders). Beide sind frei einstellbar. Empfohlen sind 4.096 bis 65.536 Blöcke pro Seite, darüber und bei feineren Rastern gilt: auf eigene Gefahr, mit deutlicher Warnung. Die Obergrenze setzt der Vanilla-Weltrand mit 59.999.968 Blöcken. Die Detailstufe legt das Raster der Stufe B fest. Die Presets sind nur Abkürzungen: Schnell 2048 x 2048, Normal 4096 x 4096, Detailliert 8192 x 8192 Zellen, frei wählbar bis hinunter zu 1 Block pro Zelle.

Blöcke pro Zelle je Weltgröße und Detailstufe:

| Weltgröße (Blöcke) | Schnell | Normal | Detailliert |
| --- | --- | --- | --- |
| 4.096 | 2 | 1 | 1 |
| 8.192 | 4 | 2 | 1 |
| 16.384 | 8 | 4 | 2 |
| 32.768 | 16 | 8 | 4 |
| 65.536 | 32 | 16 | 8 |

Speicherbedarf des Plans bei angenommenen 6 Byte pro Zelle (Höhe 2, Fluss 2, Biom 1, Straße 1): Schnell etwa 25 MB, Normal etwa 100 MB, Detailliert etwa 400 MB. Bei 1 Block pro Zelle und 65.536 Blöcken wären es rund 26 GB. Auch das ist wählbar: Der Erstellen-Bildschirm warnt deutlich und sperrt die Kombination nur, wenn Arbeitsspeicher oder Festplatte nachweislich nicht reichen.

- **Stufe A** läuft immer auf 2048 x 2048 Zellen, unabhängig von der Weltgröße. Sie ist schnell und treibt die Vorschau mit Neu-Würfeln.
- **Anzeige im Erstellen-Bildschirm:** geschätzter RAM-Bedarf, Plattenbedarf und Dauer, damit niemand versehentlich 65.536 bei höchster Detailstufe startet. Die Werte stammen aus Messungen (Phase 2), nicht aus Annahmen.
- **Ungeprüft:** Das Backen braucht zusätzlich etwa 1 bis 2 GB RAM. Im Singleplayer teilt es sich den Speicher mit dem Spiel. Früh messen.

* **Warnstufen:** Hinweis bei hohem Bedarf, deutliche Warnung bei sehr hohem Bedarf, Sperre nur bei fehlenden Ressourcen (freier Festplattenplatz, maximaler Heap der JVM). Wer die Ressourcen hat und es trotzdem will, wird nicht gehindert.
* **Mehr Zellen als ein Java-Array fasst:** 65.536 x 65.536 Zellen sind rund 4,3 Milliarden, mehr als ein int-Index (etwa 2,1 Milliarden) adressiert. Kacheln und long-Indizes von Anfang an einplanen.
* **Weltrand:** Vanilla begrenzt ihn auf 59.999.968 Blöcke pro Seite. Das ist die absolute Obergrenze der Weltgröße, praktisch setzen Speicher und Festplatte früher Grenzen.

## Multiplayer-Kompatibilität

Multiplayer-Kompatibilität ist Pflicht. Der Plan entsteht und lebt vollständig auf dem Server, Clients lesen nichts davon.

- **Serverseitig:** Plan, Backen und Chunk-Erzeugung laufen im Server, im Singleplayer im integrierten Server. Plan und Generator enthalten keinen Client-Code.
- **Ziel: Vanilla-Clients können beitreten.** Andere Worldgen-Mods arbeiten rein serverseitig, darunter Mods mit eigenen Density-Function-Typen. Das gilt für diese Mod nur, wenn sie nichts Client-Sichtbares registriert. Das klärt Spike 8.
- **Dedicated Server:** Es gibt keinen Erstellen-Bildschirm. Der Weltgenerator wird wie bei anderen Mods über level-type in der server.properties gewählt. Größe und Detailstufe kommen aus einer Konfigurationsdatei, der Seed wie gewohnt aus der server.properties.
- **Backen auf dem Server (vorgesehen):** Das Backen läuft beim ersten Start mit Fortschritt in der Konsole. Der Server nimmt erst danach Spieler an.
- **Erstellen-Bildschirm mit Vorschau** ist ein reines Client-Feature für Singleplayer und LAN-Host (Phase 6). Der Serverbetrieb darf ihn nicht voraussetzen.
- **Deterministisch und threadsicher:** Gleicher Seed und gleiche Einstellungen ergeben auf jedem Server dieselbe Welt.

### Einstellungen exportieren

Im Erstellen-Bildschirm gibt es einen Button zum Exportieren der Einstellungen. Damit überträgt man eine Welt, die im Singleplayer-Editor gefunden wurde, ohne Handarbeit auf einen Server.

- **Inhalt des Exports:** Seed, Weltgröße, Detailstufe, Terrain-Maßstab und alle weiteren Planparameter, dazu Mod-Version und Formatversion.
- **Ausgabe:** Der Button kopiert einen fertigen Textblock in die Zwischenablage und speichert ihn zusätzlich als Datei. Der Block enthält die beiden Zeilen für die server.properties (level-type und level-seed) und die Konfigurationsdatei der Mod. Der Doppelpunkt im level-type wird dabei mit Backslash geschrieben, wie es das Java-Properties-Format verlangt.
- **Konfigurationsdatei statt generator-settings:** Die Planparameter liegen in einer eigenen Datei der Mod, die der Server beim ersten Start liest. Vanilla verwendet generator-settings je nach level-type unterschiedlich, und beim Flat-Typ gab es dort Fehler. Ob ein eigener Weltgenerator den Wert zuverlässig erhält, klärt Spike 8. Bis dahin ist die Konfigurationsdatei der Weg.
- **Prüfsumme:** Der Export enthält eine Prüfsumme der Einstellungen. Der Server schreibt sie beim Start ins Log, so lässt sich prüfen, dass er dieselbe Welt plant wie die Vorschau.
- **Nur für neue Welten:** level-type und level-seed wirken bei einer bereits erzeugten Welt nicht. Der Server braucht dann einen neuen level-name.

## Minecraft-Integration

Alle Verbraucher fragen dieselbe Plan-Schnittstelle ab, damit Gelände, Biome, Strukturen und Details konsistent bleiben. Die Schnittstelle liefert pro Position unter anderem Zielhöhe, Abstand und Richtung zur nächsten Straße oder zum Fluss, Siedlungsmaske und Biom.

| Verbraucher | Minecraft-Mechanismus | Liest aus dem Plan | Hinweis |
| --- | --- | --- | --- |
| Gelände | Eigene DensityFunction-Typen im eigenen World-Preset | Zielhöhe, Abstand zu Fluss und Straße, Siedlungsmaske | Flüsse eingraben, Straßenkorridore mit maximaler Steigung glätten, Plateaus für Siedlungen |
| Biome | Eigene BiomeSource oder Wrapper um die Vanilla-Quelle | Biomraster, Flussmaske | Version 1 nutzt nur Vanilla-Biome. Flussbiome kommen vom Plan, nicht vom Klimarauschen |
| Strukturen | Eigener StructurePlacement-Typ | Siedlungsknoten, Straßenrichtung | Struktur an der Straße ausrichten. Version 1 nutzt Vanilla-Dörfer. Ob sie sich per Datapack auf den Plan umverdrahten lassen, ist zu prüfen (Spike 4) |
| Straßenbelag, Brücken, Flusswasser | Eigene Feature- oder Surface-Stufe nach der Dichte | Vektoren (Linien mit Breite) | Blockgenau. Wasser oberhalb des Meeresspiegels ist ungeprüft (Spike 3) |
| Höhlen | Vanilla-Höhlenrauschen mit Maske, später eigener Graph | Maske, später 3D-Graph | Phase 7 |

Der Plan ist 2D für die Oberfläche. Ein späterer Höhlengraph kann 3D sein.

## Wasser und Biome folgen dem Plan

Wasser und Biome werden im Plan entschieden und nicht aus Vanillas Meeresspiegel und Klimarauschen abgeleitet.

- **Wasserhöhe pro Spalte aus dem Plan:** Seen und Flüsse können über dem Meeresspiegel liegen. Ein Luftblock auf oder unter dem Meeresspiegel ist nicht automatisch Wasser. Senken unter dem Meeresspiegel können trocken bleiben, und Wasser unter dem Meeresspiegel gibt es nur, wo der Plan es setzt.
- **Biome passen zum Wasser:** Trockene Biome wie Wüste liegen abseits von Flüssen. Der Planer wählt die Lage der Biome so, dass kein Fluss durch eine vollständig trockene Wüste läuft.
- **Sumpf und See dürfen Wasser verbreitern.** Der Fluss setzt sich aber dort fort, wo er das Biom wieder verlassen würde. Die Wassermenge bleibt auf dem Weg erhalten.
- **Technische Frage:** Ob sich Vanillas Wasserfüllung abschalten oder überschreiben lässt, klärt Spike 3.

## Erweiterbarkeit als Basis für andere Mods

Die Mod ist eine öffentliche Basis. Erweiterungsmods docken an, zum Beispiel für Vulkangebiete, Fantasy-Biome, angepasste Siedlungen oder Minenstädte.

- **Drei Schichten:** Der Planer-Kern ohne Minecraft-Abhängigkeit, eine Datenebene mit eigenen DensityFunction-Typen, die sich per JSON mit Vanilla-Funktionen kombinieren lassen, und eine Java-API für alles, was Daten allein nicht können.
- **Erweiterungspunkte (Vorschlag):** Siedlungstypen und deren Standortbewertung, Straßen- und Brückentypen, Regeln von Klima zu Biom, Geländeprofile wie Tal, Plateau und Kuppe, Strukturplatzierung mit Reaktion auf das Gelände und Einhängepunkte vor und nach jeder Planphase.
- **Vanilla-Strukturen** werden per ID referenziert und mit eigener Platzierungslogik versehen. Es werden keine Mojang-Dateien ins Repository kopiert.
- **Deterministisch auch mit Erweiterungen:** Erweiterungen nutzen nur seed-abgeleitete Zufallsquellen, keine Uhrzeit und keinen globalen Zustand. Die Prüfsumme des Exports führt die aktiven Erweiterungen auf.
- **Versionierung:** Die API und das Planformat sind versioniert, damit Erweiterungen nicht bei jedem Update brechen.
- **Multiplayer-Regel für Erweiterungen:** Neue Biome per Datapack sind mit Vanilla-Clients vereinbar. Neue Blöcke, Items und Entities sind es nicht. Wer bei Vanilla-Blöcken bleibt, behält die Vanilla-Client-Kompatibilität. Spike 8 bestätigt das.
- **Lizenz:** Source-available, nicht Open Source im Sinne der OSI. Der Quellcode der Basis darf eingesehen, verändert und auch in veränderter Form weitergegeben werden (Forks), aber nur nichtkommerziell. Das gilt für jede Fassung, die auch nur einen Teil des Codes enthält, und Forks müssen unter derselben Lizenz stehen. Verkauf und andere entgeltliche Weitergabe sind Dritten untersagt, der Rechteinhaber ist davon ausgenommen. Die Lizenz gilt nur für den eigenen Quellcode der Mod. Erweiterungsmods anderer nutzen die öffentliche API, enthalten keinen Code der Basis und dürfen beliebig lizenziert werden, auch geschlossen oder kommerziell. Das stellt die Lizenz ausdrücklich klar: Die Nutzung der API macht eine Erweiterung nicht zu einer abgeleiteten Fassung. Zweck der Lizenz: Niemand soll mit dem Code Geld verdienen oder Dritte mit ihm täuschen. Der Autor will mit der Mod selbst kein Geld verdienen. Offizielle Downloads gibt es nur auf den vom Autor benannten Seiten, und jede Veröffentlichung enthält Prüfsummen. Umsetzung ohne Aufwand: Standardtext PolyForm Noncommercial 1.0.0 mit einer kurzen Zusatzerlaubnis. Sie erlaubt die Nutzung auf Servern auch mit Spendenkasse oder Rangshop und stellt klar, dass die Nutzung der API keine abgeleitete Fassung ist. Eine juristische Prüfung ist optional.

## Maßstab und feste Größen

Grundmaß ist 1 Block = 1 Meter. Der Maßstab ist einstellbar, wirkt aber nur auf die Natur.

- **Terrain-Maßstab (Standard 1,0):** skaliert Gebirgshöhe und -breite, Länge und Breite der Flüsse, Seegrößen und die Größe der Klimazonen. Ein größerer Wert macht die Landschaft weitläufiger, ein kleinerer macht sie kompakter.
- **Feste Größen, vom Maßstab unberührt:** Dörfer und Gebäude, Straßenbreite, Brücken, Spieler und Mobs. Sie stehen immer im richtigen Verhältnis zueinander.
- **Weltgröße in Blöcken bleibt gleich.** Ein größerer Maßstab bedeutet also weniger Landschaft in derselben Welt, ein kleinerer mehr.
- **Maßstab und Detailstufe sind zwei getrennte Regler.** Der Maßstab ändert, wie groß die Landschaft ist. Die Detailstufe ändert nur, wie fein der Plan sie speichert.
- **Mindestbreiten:** Auch bei kleinem Maßstab bleibt ein Fluss mindestens so breit, dass Spieler ihn als Hindernis erkennen und die Brückenlogik greift. Der Maßstab muss die Landschaft nicht unter diese Grenze drücken (Vorschlag, Zahlen legt Claude Code fest).
- **Siedlungsabstand** ist eine eigene Einstellung in Blöcken und hängt nicht am Maßstab (Vorschlag).
- **Bereich:** Vorschlag 0,25 bis 4,0, außerhalb davon mit Warnung. Der Planer rechnet intern in Metern und teilt erst beim Terrain durch den Maßstab.

### Brücken

Brücken sind von Anfang an Teil des Plans und werden nicht nachträglich auf fertiges Terrain gesetzt.

- **Querungsknoten:** Wo eine Straße einen Fluss kreuzt, legt der Planer einen Knoten an. Er enthält Position, Richtung, Spannweite, Deckhöhe und Typ.
- **Pfadfinder:** Die Straßensuche bewertet Querungen mit Zusatzkosten, die mit der Spannweite steigen. Straßen suchen deshalb schmale oder flache Stellen und bündeln sich an wenigen Querungen.
- **Typ nach Spannweite:** Furt bei flachem, schmalem Wasser, einfache Brücke bei kurzer Spannweite, Bogenbrücke bei langer. Die Schwellen sind Konfiguration.
- **Gelände:** Die Terrainformung legt Rampen und Brückenköpfe an beiden Ufern an und hält die Fahrrinne unter dem Deck frei.
- **Blockstufe, nicht Vanilla-Struktur:** Eine Brücke kann über viele Chunks reichen. Deshalb wird sie wie die Straße pro Block aus dem Plan berechnet und nicht als Struktur an einer Position gesetzt. Das bleibt reihenfolgeunabhängig und deterministisch.
- **Multiplayer:** Brücken bestehen nur aus Vanilla-Blöcken und brauchen keinen Client-Mod.
- **Phase:** Der Planer legt die Querungen in Phase 1 an, das Bauen der Brücken gehört in Phase 4 (blockgenaue Details).

## Höhenbereich und Unterwelt

Version 1 bleibt bei Vanilla-Chunks. Per Datapack erlaubt Vanilla Bauhöhen von y=-2032 bis y=2031, insgesamt 4064 Blöcke (Mojang prüft min\_y + height ≤ 2032). Eine Nether-Zone bei -10.000 Blöcken ist damit nicht möglich.

- **Konfigurierbar:** Keine festen Werte wie -64 und 320 im Code. Alles leitet sich aus dem Dimensionstyp ab.
- **Kein Cubic Chunks in Version 1:** Eine Würfel-Engine ersetzt Speicherung, Netzwerk, Kollision und Rendering. Cubic Reworked (NeoForge, Minecraft 26.2) macht das mit 16x16x16-Cubes und etwa ±2 Millionen Blöcken vertikalem Bereich, erzeugt Gelände aber nur im ursprünglichen Höhenbereich (darüber und darunter ist Luft). Cube-Änderungen liegen getrennt und sind ohne die Mod nicht mehr verfügbar. Zum klassischen Cubic Chunks fehlen belastbare Angaben für aktuelle Versionen. Eine Abhängigkeit davon würde Fabric ausschließen, denn sie ist nur für NeoForge verfügbar.
- **Rechenzeit:** Mehr Höhe heißt mehr Dichtezellen pro Chunk-Spalte, grob proportional (ungeprüft, messen). Der Plan kann Bereiche weit über und unter dem Gelände schnell als Luft oder Stein beantworten.
- **Unterwelt-Idee für Phase 7:** Die untersten tausend Blöcke als nether-artige Zone mit Lava und eigenen Biomen. Biome sind in Minecraft dreidimensional, das sollte gehen. Dimensionseigenschaften wie "Wasser verdunstet" gelten aber für die ganze Dimension, die Zone wäre also nur optisch ein Nether.
- **Plan 2D, Höhlen 3D:** Der Oberflächenplan hängt nicht von der Chunk-Technik ab. Ein späterer Wechsel würde ihn nicht berühren.

## Phasenplan

&#91;embedded content: Phasenplan · 8 Phasen mit Abnahmekriterien\]

Der Planer (Phase 1, hervorgehoben) ist der Kern: Alles Weitere liest seine Ergebnisse. Jede Phase gilt erst als fertig, wenn ihr Kriterium erfüllt ist. Phase 7 ist bewusst später angesetzt.

## Spätere Erweiterungen

Diese Punkte gehören nicht zu Version 1 und sind nur als Randbemerkung festgehalten. Hinweis für Version 1: Biome und Siedlungstypen nicht fest verdrahten, damit sie sich später erweitern lassen.

- **Eigene Biome:** zum Beispiel Vulkangebiete und allgemein Fantasy-Biome, nachträglich einbaubar.
- **Anpassbares Meer:** Das umgebende Meer soll sich ebenfalls anpassen lassen.
- **Siedlungen passen sich der Umgebung an:** Eine Küstenstadt hat eher viele Fischer und wenige Bauern.
- **Minenstädte:** Siedlungen mit riesigen Minenkomplexen.
- **Determinismus:** Alles bleibt deterministisch, solange das möglich ist.

## Risiken und frühe Spikes

Acht Annahmen tragen die Architektur und sind nicht verifiziert. Jede wird in Phase 0 mit einem kleinen Experiment beantwortet, bevor darauf aufgebaut wird. Die Spikes 5 bis 7 sind Messungen und keine Entscheidungen: Claude Code ermittelt die Werte auf dem Zielsystem und trägt sie in die Konfiguration ein.

| Spike | Frage | Entscheidet über |
| --- | --- | --- |
| 1 | Lassen sich eigene DensityFunction-Typen in 26.x registrieren und in einem eigenen World-Preset aus einer statischen Höhenkarte lesen? | Kern der Terrain-Integration |
| 2 | Kann eine eigene BiomeSource oder ein Wrapper das Biom an jeder Position aus dem Plan bestimmen, sodass Flüsse, Sümpfe und Trockengebiete zusammenpassen? | Biome vom Plan |
| 3 | Lässt sich Vanillas Wasserfüllung abschalten oder überschreiben, sodass der Plan pro Spalte bestimmt, wo Wasser steht (auch über dem Meeresspiegel, und kein Wasser in Senken darunter)? | Design der blockgenauen Stufe |
| 4 | Funktioniert ein eigener StructurePlacement-Typ, der Plan und Gelände auswertet, und lassen sich Vanilla-Strukturen darauf umschreiben? | Vanilla-Dörfer an Planknoten (Version 1) |
| 5 | Wie viel RAM und Zeit braucht das Backen bei 8192 x 8192 Zellen im Singleplayer-JVM? | Detailstufen und Voreinstellungen |
| 6 | Welche Zellgrößen nutzen die Vanilla-noise\_settings (size\_horizontal, size\_vertical) tatsächlich? | Auflösung der Terrainformung |
| 7 | Wie stark steigt die Chunk-Rechenzeit bei 4064 statt 384 Blöcken Höhe? | Höhenbereich-Konfiguration |
| 8 | Läuft die Mod rein serverseitig, sodass unmodifizierte Vanilla-Clients beitreten können, solange Erweiterungen nur Vanilla-Blöcke nutzen? | Multiplayer-Kompatibilität |

Weitere Risiken: Minecraft-Updates verschieben Worldgen-Felder (dafür Logik in Java), und die Mod ist nicht mit anderen Terrain-Mods kombinierbar. Vor jeder Übernahme von Azgaar-Code die LICENSE-Datei selbst lesen. Die Algorithmen werden nachgebaut, nicht von JavaScript portiert.

## Offene Entscheidungen

Ein Punkt ist noch nicht entschieden. Er blockiert nichts: Claude Code legt Startwerte fest, die du am Viewer korrigierst.

- [ ] Zahlen bei Maßstab 1,0: Breite von Flüssen und Straßen, Brückentypen und Spannweiten, Abstand zwischen den Dörfern, Höhe der Gebirge. Startwerte legt Claude Code in Phase 1 als Konfiguration fest (Vorschlag).

## Quellen und Referenzprojekte

Stand der Recherche: 30.11.2026. Die ersten vier Seiten wurden geöffnet und geprüft, die übrigen nur als Suchauszug gelesen.

**Geöffnet und geprüft**

- [Fabric for Minecraft 26.1](https://fabricmc.net/2026/03/14/261.html): unobfuskiert, Java 25, Loom 1.15, Gradle 9.4.0, neue Loom-Plugin-ID
- [Minecraft Java Edition 26.3](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-3): Worldgen-Änderungen (aquifers-Objekt, worldgen/feature)
- [Cubic Reworked](https://www.curseforge.com/minecraft/mc-mods/cubic-reworked): Würfel-Engine für 26.2 auf NeoForge
- [FMG-to-MC](https://modrinth.com/mod/fmg-to-mc): Azgaar-Import nach Minecraft, Alpha, Version 1.20.1 auf Fabric, Maßstab etwa 1:125

**Nur als Suchauszug gelesen**

- [Fabric: Porting to 26.1](https://docs.fabricmc.net/develop/porting/)
- [NeoForge for Minecraft 26.1](https://neoforged.net/news/26.1release/): vierteilige Versionsnummern
- [Genévaux et al. 2013, Terrain Generation Using Procedural Models Based on Hydrology](https://www.cs.purdue.edu/homes/bbenes/papers/Genevaux13ToG.pdf): erst Flussnetz, dann Terrain
- [Fabric Wiki: Custom Chunk Generators](https://wiki.fabricmc.net/_export/raw/tutorial:chunkgenerator): Hinweis, keinen eigenen ChunkGenerator zu bauen
- [Density function (Spiegel des Minecraft Wiki, 11/2025)](https://wiki.ronlab.site/content/minecraftwiki_en_all_maxi_2025-11/Density_function): Zellgröße size\_horizontal x 4
- [Mojang-Bugtracker MC-278998](https://bugs-legacy.mojang.com/browse/MC-278998): Grenze min\_y + height ≤ 2032
- [Higher Heights Datapack](https://modrinth.com/datapack/higher-heights-datapack): 4064 Blöcke Höhe per Datapack
- [Tectonic auf Modrinth](https://modrinth.com/mod/tectonic): unterstützt 1.21.1 und 26.1
- [NovoAtlas](https://modrinth.com/mod/novoatlas): Höhen- und Biomkarte als Datapack importieren
- [Azgaar's Fantasy Map Generator auf GitHub](https://github.com/Azgaar/Fantasy-Map-Generator): Die Repo-Seite nennt die Lizenz nicht. Drittquellen sagen MIT, die LICENSE-Datei wurde 2024 angepasst. Vor jeder Code-Übernahme selbst lesen
- [GamingOnLinux zu 26.3](https://www.gamingonlinux.com/2026/09/minecraft-java-edition-26-3-wilderness-bound-update-released/page=1/)

* [Minecraft Wiki: /worldborder](https://minecraft.wiki/w/Commands%2Fworldborder): Weltrand maximal 59.999.968 Blöcke
* [Mojang-Bugtracker MC-233073](https://bugs-legacy.mojang.com/browse/MC-233073): bestätigt die Obergrenze von 59.999.968

- [JGWAS](https://www.curseforge.com/minecraft/modpacks/jgwas/install): rein serverseitiges Worldgen-Modpack, Vanilla-Clients können beitreten
- [More Density Functions](https://modrinth.com/mod/more-density-functions): zusätzliche Density-Function-Typen, serverseitig
- [Terra auf einem Fabric-Server](https://github.com/PolyhedralDev/TerraWiki/wiki/Creating-a-Terra-World-on-a-Fabric-Server): Weltgenerator per level-type in der server.properties
