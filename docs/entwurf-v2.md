# Entwurf v2: Feature-Plan, Bedingungen, Erweiterungs-API

Stand: 16.12.2026. Entwurf mit Umsetzungsstand: Meilensteine 0 bis 9c sind umgesetzt (Abschnitte 27 bis 39, Tabelle in Abschnitt 18). Die Abschnitte 40 und 41 sind Entwürfe ohne Umsetzung (40.1 bis 40.2 teilweise: Meilenstein 10a). Eine Gegenprüfung von Doku und Code steht in `docs/code-review-2026-12.md`. Er ersetzt den Aufbau von v1 (Branch `v1`, Stand 17ff3eb) und weicht an mehreren Stellen von `docs/spec/` ab (siehe Abschnitt 17).
Alles hier stammt aus dem Gespräch mit dem Repo-Besitzer. Abschnitte 20 bis 26 kamen später dazu (Kompatibilität, Boxen, Kollisionen, Befehle und UI, Versionen, weitere Festlegungen, Module). Was ich ergänzt oder angenommen habe, steht unter "Annahmen und offene Fragen" (Abschnitt 16).

## 1. Ziel und Grenze

Eine Welt entsteht aus einem **Plan-Dokument**. Das Dokument enthält Features (Flüsse, Straßen, Dörfer, Vulkane ...), die man von Hand setzt oder zufällig erzeugen lässt. Alles Übrige wird deterministisch darum herum berechnet.

**Alles, was Inhalt der Welt ist, schreiben wir selbst:** Gelände, Wasser, Biome (Zuordnung), Straßen, später Bäume, Erze, Höhlen, Dörfer. Vanillas Generierung wird nicht aufgerufen.

**Was Engine bleibt** (das ist keine Generierung): Chunk-Speicherung, Licht, Blockzustände, Heightmaps, Mob-Verhalten, Netzwerk, Biom-Einträge als Registry-Objekte (der Client braucht sie für Farben, Himmel und Wetter).

**Sprache: Java.** Ein Wechsel zu nativem Code würde Determinismus (Gleitkomma über Plattformen) und Verteilung (Binärdateien je System) erschweren. Die Geschwindigkeit entsteht durch gespeicherte Pläne, Kacheln und Neuberechnung nur geänderter Bereiche. Heiße Schleifen arbeiten auf flachen Arrays, damit einzelne Kerne später austauschbar bleiben (zum Beispiel per Foreign-Function-API oder Grafikkarte).

## 2. Grundsätze

1. Das Plan-Dokument ist die Identität einer Welt (nicht der Seed).
2. Der Seed liefert nur Zufall für alles, was nicht festgelegt ist, und speist den Zufallsplaner.
3. Von Hand Gesetztes ist fest. Der Zufallsplaner plant darum herum und überschreibt nichts.
4. **Lokale Änderung bleibt lokal.** Ein verschobener Vulkan ändert nur seine Umgebung. Dort, wo er vorher stand und nichts anderes gesetzt ist, wird normal gerechnet.
5. Der Kern kennt keine konkreten Features. Ein Vulkan ist ein generisches Feature, andere Erweiterungen reagieren per Abfrage. Eine Welt darf ganz ohne Features auskommen.
6. Auch unsere eigenen Features nutzen nur die öffentliche API.
7. Berechnung ist rein deterministisch (nur Dokument, Plan und Zufallsstrom des Features als Eingabe).
8. Geschwindigkeit geht vor Speicher: Der Plan wird einmal gebacken und gespeichert.
9. Der Planer-Kern ist reines Java ohne Minecraft-Abhängigkeit (wie in der Spec).

## 3. Das Plan-Dokument

Inhalt:
- Formatversion (Kern) und Weltgröße.
- Seed.
- Liste der Erweiterungen mit Versionen (Teil der Weltidentität).
- **Sperrliste:** Feature-Typen (auch per Namespace), die nicht automatisch erzeugt und nicht im Editor angeboten werden. Sie steht im Dokument und nicht in der Serverkonfiguration, weil sie ändert, was die Welt erzeugt.
- Die Features (Baumstruktur, Abschnitt 4).

Regeln:
- Unbekannte Felder bleiben beim Laden und Speichern erhalten, damit ältere Versionen neuere Dokumente nicht beschädigen.
- Fehlt eine im Dokument genannte Erweiterung, bricht der Serverstart mit einem Fehler ab, der die Erweiterung nennt. Ein Werkzeug außerhalb des Servers entfernt bewusst alle Features einer Erweiterung aus dem Dokument.
- Gesperrte Typen, die im Dokument stehen, bleiben als Daten, bauen aber nichts (Warnung im Log).
- Zoomstufe, Auswahl und Ebenenschalter des Editors gehören nicht ins Dokument.

## 4. Feature-Modell

```
Feature
  id         stabil und eindeutig; bestimmt den Zufallsstrom des Features
  type       Namespace:name, zum Beispiel "plannedworld:river"
  geometry   Point | Polyline (je Punkt Attribute wie Breite) | Polygon
  vertical   optional; Standard "Oberfläche" (Vorbereitung für Untergrund, Abschnitt 14)
  params     vom Menschen einstellbar: Name -> Wert (Zahl, Text, Auswahl, Vektor, Verweis)
  attributes vom Generator berechnet und für andere lesbar (zum Beispiel Einwohnerzahl)
  tags       Menge von Texten ("water", "hot", "settlement")
  origin     manuell | generiert (mit Generator-ID)
  mustHave   Schalter: das Feature existiert, auch wenn Bedingungen nicht erfüllt sind
  children   enthaltene Features (Baum)
  relations  Verweise auf andere Features (keine Besitzbeziehung)
  (abgeleitet) bounds = Geometrie plus Einflussradius, für Raumindex und Neuberechnung
```

**Enthalten und Verweis sind verschiedene Beziehungen.**
- *Enthalten* (`children`): Ein Dorf besteht aus Mauer, Marktplatz, Vierteln. Position des Kindes relativ zum Elternteil, es zieht mit. Löschen des Elternteils löscht die Kinder (der Editor warnt). Baum, keine Zyklen, begrenzte Tiefe. Der Einflussbereich des Elternteils umfasst die Kinder.
- *Verweis* (`relations`): "Straße verbindet A und B", "Zufluss mündet in Fluss C". Keine Besitzbeziehung, frei verknüpfbar.
- Ein Feature ist nur dann Kind, wenn es ausdrücklich so angelegt oder erzeugt wurde. Zufällig im selben Gebiet zu liegen genügt nicht.
- **Feature-Grenze:** Ein Feature ist, was Planer, Editor oder Erweiterungen kennen oder einzeln ändern müssen. Einzelne Häuser sind keine Features, sie entstehen beim Bauen aus den Parametern des Dorfes.
- `origin` und `mustHave` gelten pro Feature, also auch pro Kind (nur die Mauer von Hand ändern, der Rest bleibt generiert).

## 5. Registrierung eines Feature-Typs

Eine Erweiterung registriert pro Typ:
- Parameter-Schema: Typ, **harte Grenzen**, optional empfohlener Bereich, Standardwert (der Editor baut daraus Eingabefelder und lässt nichts außerhalb der Grenzen zu).
- Geometrieart und Einflussradius.
- Tags.
- **Beitrag zu Feldern** beim Planen (Abschnitt 10), später **Bauen** beim Chunk-Erzeugen.
- `attachesTo`: Typ-IDs oder **Tags**, an die sich der Typ als Teil hängen kann (Schmied: `tag:settlement`).
- `binding`: `free` (Standard, kann auch allein stehen) oder `bound` (braucht ein Elternteil).
- Anzahl pro Elternteil (`max 1`) und Kategorie für die Anzeige.
- **Priorität** (ganze Zahl, Standard je Typ, je Instanz überschreibbar): Vorrang bei knappen Plätzen oder Budgets. Nicht zu verwechseln mit dem **Gewicht** der Bedingungen, das die Wahrscheinlichkeit im Zufallsmodus bestimmt.
- Platzbedarf und Lagewünsche (Grundfläche, "nah am Markt", "am Wasser").
- **Geländeveränderung:** wie stark das Feature das Gelände verändern darf.
- Bedingungen und Abhängigkeiten (Abschnitte 6 und 7).

Beim Serverstart scannt der Kern alle Registrierungen, sortiert nach ID (unabhängig von der Ladereihenfolge der Erweiterungen) und baut den Index "welcher Typ kann sich an welchen Elternteil hängen". Er prüft Konsistenz: unbekannte Typen und Bedingungen, Zyklen, ungültige Schemata. Fehler sind Startfehler.

Ein Elternteil-Typ zeigt im Editor automatisch alle möglichen Teile (gruppiert nach Kategorie). Pro Teil: **mustHave**, **automatisch** (Bedingungen und Gewicht entscheiden) oder **aus**.

## 6. Bedingungen

Bedingungen sind **registrierbare Bausteine** und nicht Teil des Features. Features nennen sie in ihren Daten als Liste `{typ, parameter}`.
- Neue Bedingung = neu registrieren. Kein vorhandenes Feature muss sich ändern.
- Verknüpfungen `alle`, `eine von`, `nicht` sind eingebaut.
- Neue Parameter bekommen Standardwerte. Ändert sich die Bedeutung, bekommt die Bedingung eine neue ID (`near_water_v2`).
- Beispiele: Nähe zu Gewässer (mit Mindest- und Höchstgröße), Höhenbereich, Temperaturbereich, Biom-Auswahl, Einwohnerzahl, Vorhandensein anderer Features.
- Jede Bedingung **deklariert, was sie liest** (Felder, Feature-Typen, Umkreis). Daraus ergeben sich die Auswertungsreihenfolge und die Neuberechnung nach Änderungen.
- Ergebnis: ja/nein, optional ein **Gewicht** (Wahrscheinlichkeit im Zufallsmodus) und eine **Begründung** als Text.
- **Nur Lesen und ohne Nebenwirkung:** Zugriff nur über die Lese-API (Planfelder, Feature-Index, Parameter und Attribute). Keine Spieler, keine Uhrzeit, kein Zufall außerhalb des Feature-Zufallsstroms.
- Ort der Prüfung: Zulassung am Elternteil (Dorf liegt nahe Gewässer), Lagewunsch auf Parzellenebene (Fischerhütte am Ufer). Dieselbe Bedingung kann beides sein.
- Die Daten, die eine Bedingung braucht, muss eine Stufe veröffentlichen (zum Beispiel "zusammenhängende Wasserfläche mit Größe"). Braucht eine neue Bedingung neue Daten, bringt sie eine eigene Analysestufe mit.

## 7. Abhängigkeiten (`needs`)

Eine Bedingung liest nur. Etwas zu erzeugen ist eine Abhängigkeit:
`needs: [{ typ: Markt, im: Elternteil, erzeugen: wenn_fehlt }]`

Der Kern sucht einen vorhandenen Markt im selben Elternteil. Fehlt er, versucht er, einen zu erzeugen (mit dessen eigenen Bedingungen). Gelingt das, wird das Feature mit der Abhängigkeit weiter geprüft und eventuell erzeugt. Gelingt es nicht, gibt es das Feature nicht, und die Begründung nennt den Grund ("Schmied: Markt konnte nicht erzeugt werden, kein freier Platz").
- Der erzeugte Markt ist ein normales generiertes Kind.
- Die Reihenfolge ergibt sich aus dem Abhängigkeitsgraph (zuerst Markt, dann Schmied). Zyklen sind ein Startfehler. Die Tiefe ist begrenzt.
- Reihenfolge bei unabhängigen Kindern: erst nach Abhängigkeiten, dann nach **Priorität** (höher zuerst), bei Gleichstand nach ID. So bekommt ein wichtiger Schmied den letzten freien Platz vor dem Theater. Das Ergebnis hängt so nicht von der Berechnungsreihenfolge ab.

## 8. Teile und Plätze

**Überholt in Teilen durch Abschnitt 39 (Plots als Features, noch nicht umgesetzt).** Damit zufällig erzeugte Dörfer ihre Kinder unterbringen, stellt der Elternteil-Typ **Plätze** bereit (`plot:large`, `plot:near_market`), und das Kind deklariert, welchen Platz es braucht. Der Elternteil muss seine Kinder (nach ID sortiert) zuerst als feste Eingaben behandeln, ihre Flächen reservieren und erst danach den Rest zufällig füllen.

Dadurch ändert ein neuer Schmied das Layout dieses Dorfes (Parzellen verschieben sich), aber nichts außerhalb. Völlig vermeiden lässt sich das nicht, solange der Rest zufällig gefüllt wird.

## 9. Gültigkeit und Meldungen

| Stufe | Bedeutung | Folge |
| --- | --- | --- |
| Warnung | Bedingungen nicht erfüllt, Feature ist aber `mustHave` | wird gebaut. Anzeige im Editor über dem Elternteil, sonst über dem Feature. Der Elternteil zeigt die Zahl der Warnungen seiner Kinder. |
| Fehler | Feature ist nicht baubar (zum Beispiel Einwohnerzahl passt nicht in das einebnbare Gebiet) | Backen schlägt fehl, der Benutzer muss es beheben. |
| Nicht erzeugt | Bedingungen scheitern, Feature nicht `mustHave` | es existiert nicht, nur die Begründung bleibt. |

Von Hand gesetzte Features bleiben immer. Zu jedem `mustHave`-Feature gibt es immer den Schalter, auch wenn es nicht alle Bedingungen erfüllt.

**Machbarkeit bei Parametern:** Parameter wie Einwohnerzahl sind einstellbar. Beim Backen wird geprüft, ob sie machbar sind. Gelände und Umgebung passen sich den Werten an, innerhalb der `Geländeveränderung`, die das Feature zulässt. Darüber gibt es den Fehler.

## 10. Felder und Stufen

- **Felder** sind Schichten auf dem Raster: Höhe, Feuchte, Temperatur, Wasserstand und weitere. Erweiterungen dürfen eigene Felder registrieren (zum Beispiel Erzreichtum).
- Die **Feuchte pro Zelle** ist ein Grundfeld. Sie entsteht aus Basisrauschen und den Beiträgen der Features (Wasser erhöht sie). Daraus wählen Regeln später das Ökosystem (Sumpf und so weiter).
- **Basislandschaft:** zunächst sehr einfach. Auch sie ist über dieselbe API registriert und eine ersetzbare Stufe.
- **Stufen** deklarieren, welche Felder und Features sie lesen und schreiben. Der Kern ordnet die Reihenfolge selbst und erkennt Zyklen. Reihenfolge der Grundstufen: Basisfelder, Gewässer und Straßen (zuerst geplant), Gelände um sie herum, Klima und Ökosysteme, Feature-Erzeugung mit Bedingungen, Bauen.
- Bäume und Erze sind später **Werte** (Dichte, Reichtum), die über die API gesetzt werden, eventuell nach Ökosystem. Dazu gibt es einen späteren Entwurf.

## 11. Zufall und Stabilität

- Jedes Feature bekommt seinen Zufallsstrom aus Seed und **Feature-ID**, nicht aus der Berechnungsreihenfolge. Ein neues Feature verändert die anderen nicht.
- Jedes Feature wirkt nur im begrenzten Einflussbereich (`bounds`).
- Der **Zufallsmodus** ist ein Generator, der aus dem Seed ein Dokument erzeugt. Er läuft als eine Erweiterung unter anderen über die öffentliche API.
- Bereits erzeugte Chunks ändern sich nicht, wenn man später den Plan ändert. Bearbeitung ist sinnvoll vor dem Erkunden oder in einer Planungsumgebung.

## 12. Backen und Speicherung

- Beim Erstellen der Welt wird der Plan **einmal gebacken** und im Weltordner gespeichert. Der Server liest ihn beim Start, er rechnet nicht neu.
- Gespeichert werden Feature-Liste (mit den Ergebnissen der Bedingungen) und Feldschichten als **Kachelpyramide** (Kacheln von etwa 256×256 Zellen mit heruntergerechneten Stufen). Das ermöglicht Zoom im Editor, grobe Vorschau zuerst und Neuberechnung nur geänderter Kacheln.
- Größenordnung (Schätzung, noch nicht gemessen): Welt 16384, 8 Blöcke je Zelle ergibt 2048² Zellen. Eine Schicht ist etwa 16 MB, mit etwa sechs Schichten etwa 100 MB roh, komprimiert weniger. 1 Block je Zelle über die ganze Welt wäre mit etwa 1 GB je Schicht zu groß, deshalb gibt es feinere Daten nicht flächendeckend.
- Kacheln werden bei Bedarf geladen (Index, Zwischenspeicher mit Verdrängung), nur die Kacheln nahe der Spieler liegen im Speicher.
- **Grobe und feine Daten:** Es gibt überall eine grobe Schicht (etwa 8 Blöcke je Zelle). Feine Kacheln (feiner, bis 1 Block je Zelle) gibt es nur dort, wo Features wirken, also im Einflussbereich (`bounds`) plus Rand. Sie werden als **Abweichung** zur hochgerechneten groben Schicht gespeichert (fein minus grob). Am Ende des Einflussbereichs fällt sie auf null, deshalb gibt es keinen Sprung zwischen feinen und groben Bereichen. Außerhalb liefert das Chunk-Erzeugen das Feindetail aus Rauschen.
- **Die Auflösung ist je Schicht einstellbar.** Ob so viel Detail sinnvoll ist, wird gemessen (Meilenstein 2 und 3), bevor wir es festschreiben.
- **Schätzung vor dem Backen:** Aus Weltgröße, Auflösungen und Fläche der Feature-Bereiche (also ohne Backen) wird eine Größe auf Platte, Arbeitsspeicher und Dauer geschätzt (als Spanne). Der Benutzer muss sie bestätigen. Reichen die verfügbaren Ressourcen nicht, wird das Backen abgelehnt, mit dem Grund.
- Das Feindetail entsteht beim Chunk-Erzeugen aus dem gespeicherten Plan, dem Seed und dem Zufallsstrom der Features.
- Der Gesamtplan wird gegen die Dokument-Prüfsumme (Dokument, Erweiterungen und ihre Versionen) validiert. Passt sie nicht, gibt es einen Fehler.
- Das Backen läuft asynchron und lässt sich abbrechen.
- **Backen als eigener Prozess** (Vorschlag aus dem Gespräch): Der Backer ist reines Java im Kern, ohne Minecraft. Er läuft als Kommandozeilenprogramm oder aus dem Editor in einer eigenen JVM mit eigenen Speichereinstellungen (`-Xmx`), auch auf einer anderen Maschine. Ein Server kann ihn selbst als Kindprozess starten. Der Server liest danach nur die gebackenen Kacheln. So braucht der Server-Start keinen riesigen Heap.
- **Failsafe:** Das Backen schreibt in ein temporäres Verzeichnis. Nur bei Erfolg wird es atomar an die Stelle des Weltordners gesetzt. Bei Abbruch, zu wenig Speicher oder voller Platte wird das temporäre Verzeichnis vollständig gelöscht, der Weltordner bleibt unverändert, und der Benutzer bekommt eine Meldung mit dem Grund. Freier Plattenplatz wird vorher und während des Backens geprüft. Dass der Backer ein eigener Prozess ist, hilft dabei: Ein Speicherfehler beendet nur ihn, und der aufrufende Prozess räumt auf.
- **Große Daten in Java:** Ein Array hat höchstens etwa 2,1 Milliarden Elemente. Deshalb liegen Schichten in Kacheln (Arrays begrenzter Größe) oder außerhalb des Heaps (Speichersegmente der Foreign-Memory-API, Größen als `long`).

## 13. Chunk-Erzeugung

Ein eigener `ChunkGenerator` (wie in v1) liest den gespeicherten Plan und die Feature-Bauer. Die Biom-Quelle bildet Ökosysteme auf Biom-Einträge ab (datengetrieben, beliebig viele eigene Biome per Datendatei). Die Biomabfrage ist 3D, wir nutzen anfangs nur die Oberfläche.

Kompatibilitätsziele stehen in Abschnitt 20, das Bauen über Chunk-Grenzen in Abschnitt 21.

**Getestet (Meilenstein 0, Spike 9):** Das eigene Biom aus dem Datenpaket kommt in den Registry-Daten an, ein Vanilla-Protokoll-Client tritt bei, und die erzeugten Chunks enthalten das Biom. Ein echter Vanilla-Client, Iris mit Shader-Paket und Distant Horizons (nur Client) funktionieren. Distant Horizons läuft auch auf dem Server (Vorgenerieren). Offen: Singleplayer mit Mod, wird mit dem Editor geprüft.

**Befund aus dem Client-Test (v1):** Biom- und Strandgrenzen sind eckig (Treppen mit Zellbreite, bei v1 grob 8 Blöcke), ebenso der Übergang zum Meer. Ursache in v1: `Plan.biomeAt` liest die nächste Rasterzelle (kein Interpolieren, kein Rauschen an der Kante), und die Oberflächenblöcke folgen derselben Zelle. **Anforderung für v2:** Übergänge werden pro Spalte aus Feldern berechnet (interpolierte Werte, Kanten mit feinem Rauschen gestört, Strand aus Höhe und Hangneigung statt aus der Rasterzelle). Die Biom-ID folgt aus diesen feinen Werten, nicht aus der groben Zelle. Das gehört in Meilenstein 2 (Chunk-Erzeugung) und in den Test (Übergangsbreite, keine Kanten ausgerichtet an Raster oder Chunk-Grenzen).

## 14. Untergrund (Vorbereitung, noch nicht implementiert)

- Features haben das optionale Feld `vertical`: absolut, relativ zur Oberfläche oder relativ zum Grundgestein. Standard ist die Oberfläche.
- Felder und Kacheln haben eine vertikale Adresse, die zunächst immer "Oberfläche" ist. Für den Untergrund kommen später grobe 3D-Felder (gestapelte Schichten, etwa 32×32 Blöcke horizontal, einige Schichten vertikal; Annahme).
- Untergrund und Oberfläche sind getrennte Stufen. Die Oberfläche wird zuerst geplant. Untergrund-Features dürfen sie lesen. Die Oberfläche hängt nur vom Untergrund ab, wenn ein Feature das ausdrücklich deklariert (vermeidet Zyklen).
- Biome sind in Minecraft bereits 3D abfragbar.
- Ansprüche (Abschnitt 22) haben eine vertikale Ausdehnung. Ein Oberflächen-Anspruch kollidiert nicht mit einem Untergrund-Feature.

## 15. Editor (nur Planung)

- Zuerst ein Programm außerhalb von Minecraft auf dem Planer-Kern, 2D-Ansicht, mit Zoom (Kachelpyramide).
- Später ein Hub im Spiel (serverfreundlich): Features im 3D-Raum setzen und einstellen. Berechnung der Vorschau grob und asynchron, genaueres Backen auf Wunsch. Darf Spieler nicht laggen oder vom Server werfen.
- Der Editor zeigt Begründungen, Warnungen und die möglichen Teile eines Elternteils (Abschnitte 5 und 9). Die UI wird später gesondert entworfen.
- Datenhaltung und Ansicht sind getrennt: Der Editor ist ein Betrachter des Dokuments.

## 16. Annahmen und offene Fragen

Entschieden:
1. Kinder werden mit dem Elternteil gelöscht (der Editor warnt).
2. Die Sperrliste gehört zum Dokument und wird vor dem Backen festgelegt. Eine Änderung macht den gebackenen Plan ungültig (Prüfsumme), er muss neu gebacken werden. Instanzen gesperrter Typen werden beim Ändern der Liste nicht aus dem Dokument gelöscht, sie bauen nur nichts (Warnung im Log).
3. Von Hand gesetzte Features ignorieren Bedingungen. Der Editor zeigt, welche Bedingungen nicht erfüllt sind.
4. Reihenfolge der Kinder: Abhängigkeiten, dann Priorität pro Feature (Typ-Standard, je Instanz änderbar), dann ID (Abschnitte 5 und 7).
5. Feine Kacheln werden nur dort gespeichert, wo Features wirken, sonst gibt es grobe Daten (Abschnitt 12). Der Speicher ist kein Hindernis, solange vor dem Backen eine Schätzung angezeigt und bestätigt wird.
7. Vanilla-Chunk-Format und Vanilla-Blöcke bleiben. Keine Würfel-Welten und keine eigenen Chunk-Daten, damit Distant Horizons, Shader und Mods möglich bleiben (Abschnitt 20).
8. Der Kern ist chunk-unabhängig und arbeitet auf Boxen. Vorgenerieren der Feature-Bereiche ist eine Aufgabe des Adapters (Abschnitt 21).
9. Kollisionen werden über Reihenfolge, Ansprüche, Priorität und Härte gelöst. Ein Oberflächenfluss durch einen Vulkan geht nur mit dem passenden Untergrund-Feature (Abschnitt 22).
10. Änderungen am Dokument laufen intern als Änderungsobjekte. Eine UI im Spiel ist vorgesehen, nicht nur Befehle (Abschnitt 23).
11. Kein Festlegen alter Algorithmen. Ein Wechsel der Version mitten im Durchgang wird nicht empfohlen, Unterversionen sind auf eigene Gefahr (Abschnitt 24).
12. Modulstruktur `api`, `core`, `base`, `mod`, `editor` (Abschnitt 26).
13. Wasserfluss in großen Welten: zuerst exakt im Speicher mit Kacheln und Regionen als Datenstruktur, für große Welten hierarchisch (grobes Flussnetz, regionale Verfeinerung). Exakte Auslagerung auf Platte nur bei ausdrücklichem Bedarf (Abschnitt 25).
14. Fehler einer Erweiterung beim Chunk-Erzeugen: das Feature wird übersprungen und der Fehler wird an drei Stellen gemeldet: im Spiel (Chat für Operatoren und auf dem Server für alle mit Rechten, dazu die Meldung im Editor und Hub), in der Konsole und im Log. Die Meldung nennt Erweiterung, Feature-Typ und ID (Abschnitt 25).
15. Verhalten bei Kollision mit einem Anspruch legt das **betroffene** Feature selbst fest, nicht der Anspruchsinhaber (Abschnitt 22).
16. Format des Plan-Dokuments: kompaktes, schnelles Binärformat, kein JSON. Es wird von keinem Menschen gelesen. Für Fehlersuche und Tests gibt es einen Export als Text, der aber nicht das Speicherformat ist.
17. Erweiterungen sind zuerst reines Java. Später kommt eine rein datengetriebene (JSON-)Schicht für einfache Features dazu, zum Beispiel Zufallsfeatures, die nur irgendwo auftauchen sollen. Sie nutzt dieselbe Registry (Abschnitt 26).
18. Sprachen: Englisch ist die Hauptsprache und der Rückfall, dazu Deutsch und Spanisch. Übersetzungen, die maschinell erzeugt wurden, werden in der Oberfläche mit einem Hinweis gekennzeichnet (Abschnitt 25).
19. **Flüsse brauchen Anschlüsse.** Ein Fluss darf nur an bestimmten Feature-Typen beginnen und enden, nicht irgendwo. Der Fluss-Typ deklariert dafür einen Anfang (zum Beispiel eine Quelle: Grundwasseraustritt an einer Gebirgswand) und ein Ende (zum Beispiel ein Bergsee, ein See oder das Meer). Das sind Anschluss-Bedingungen im Sinne von Abschnitt 6 und Abhängigkeiten im Sinne von Abschnitt 7: Fehlt ein Anfang, wird er als Feature (Quelle) miterzeugt, fehlt ein Ende, wird ein passendes Ziel gesucht oder miterzeugt. Von Hand gesetzte Flüsse ohne Anschluss bekommen eine Warnung (Abschnitt 9).
20. **Wasserstand und Tiefe sind Parameter des Fluss-Features.** Der Wasserspiegel eines Flusses fällt entlang des Laufs nur ab, mit begrenztem Gefälle. Wo das Gelände steiler ist, entscheidet der Fluss-Typ: Stufe, Wasserfall oder Verlauf um das Hindernis. Wasser darf nicht an Kanten überlaufen und seitlich auslaufen (Befund aus v1: Flüsse laufen an Höhenstufen über und sind nur etwa einen Block tief). Tiefe, Breite und Ufer sind Parameter des Typs und je Instanz änderbar (Abschnitt 5).

Annahme:
6. Die Zahlen zu Speicher (Abschnitt 12) und Untergrundauflösung (Abschnitt 14) sind Schätzungen. Große Datensätze sind kein Problem, wenn sie in Kacheln liegen, indexiert sind und nur bei Bedarf geladen werden. Engpässe sind eher Rechenzeit und Arbeitsspeicher beim Backen, Plattenplatz bei Sicherungen und Server-Hosting sowie Algorithmen mit globalem Bedarf (Wasserfluss).

Offen:
- Sehr große Welten: Auflösung in Abhängigkeit von der Weltgröße (Abschnitt 25).
- Binärformat im Detail (Aufbau, Versionierung des Formats und der Erweiterungen).
- Wie genau Plätze (Abschnitt 8) für verschiedene Elternteil-Typen aussehen. Das hängt vom ersten Elternteil-Typ ab (Dorf) und wird dort festgelegt.
- Umgang mit gleichzeitigem Bearbeiten durch mehrere Spieler im Hub.
- Bäume und Erze als Werte (Abschnitt 10).
- Bau und Stile der Dörfer (Mauer, Beruf, Stil).

## 17. Abweichungen von der Spec

- Vanilla-Generierung wird nicht mehr genutzt (ersetzt Prinzip 3 aus v1 weiter). Das Chunk-Format, Vanilla-Blöcke und die Möglichkeit, dass Vanilla-Clients beitreten, bleiben (Abschnitt 20).
- Der Seed ist nicht mehr die Weltidentität, sondern der Plan.
- Zusatz zur Spec: Features, Bedingungen, Abhängigkeiten, Erweiterungs-API, Untergrund-Vorbereitung.
- Feature-Platzierung (Bäume, Erze) wird nicht durch Vanilla-Dekoration erledigt, sondern über die API.
- Die Spec-Stufen A und B (Grobplan, Gelände-Backen) bleiben als Idee erhalten (Planen, Backen), aber als Stufen im neuen Kern.

## 18. Meilensteine

| Nr. | Inhalt | Ergebnis |
| --- | --- | --- |
| 0 (erledigt, Spike 9) | Test: eigene Biome und eigener Chunk-Generator mit Vanilla-Client, Registry-Synchronisierung, Spawn. Testwelt und Checkliste für Distant Horizons und Shader (Test macht der Repo-Besitzer am eigenen Rechner) | Ja/Nein für Abschnitt 13 und 20, Spike-Bericht |
| 1 (erledigt, Abschnitt 27) | Kern: Dokument laden und speichern, Feature-Modell, Registrierung, Raumindex, Felder, Stufen | Dokument rein, Felder raus, Tests |
| 2 (erledigt, Abschnitt 28) | Backen und Speichern (Kachelpyramide), Prüfsumme, Box-Bau-API mit Zerlegungstest, Chunk-Generator liest den Plan. Vorgenerieren entfällt (siehe Abschnitt 28) | Spielbare einfache Landschaft ohne Features |
| 3 (erledigt, Abschnitt 29) | Features: Gewässer und Straßen als erste Features, Beiträge zu Feldern, Ansprüche und Kollisionsregeln | Gelände um Gewässer und Straßen |
| 4 (erledigt, Abschnitt 30) | Bedingungen, Abhängigkeiten, Teile und Plätze (erster Elternteil: einfaches Dorf) | Schmied-Beispiel läuft |
| 5 (erledigt, Abschnitt 31) | Zufallsmodus (Generator) als Erweiterung | Seed erzeugt ein Dokument |
| 6a, 6b (erledigt, Abschnitte 32 und 33) | Plan-Karte im Spiel (Taste M) und Overlay in der Welt (Taste O) | Plan ansehen, ohne Chunks zu erzeugen |
| 7 (erledigt, Abschnitt 34) | Feld-Ansichten (Taste J), Plan gegen tatsächliche Werte | Debugging der Felder |
| 8a, 8b (erledigt, Abschnitte 35 und 36) | Kontinente im Plan, glatte Basishöhe, generierte Kontinente | Land und Meer kommen aus dem Plan |
| 9a, 9b (erledigt, Abschnitte 37 und 38) | Stufen und Gebiete, Landformen (Gebirge, Plateau, Wasserfläche, Ebene) | Landschaft in groben Formen |
| 9c (geplant, Abschnitt 39) | Plots als Features, danach Klippe und weitere Detail-Typen, Siedlungsplaner | |
| 10, 11 (geplant, `docs/terrain-redesign.md`) | Klima und Biome, Zonen und Erzeugung Ebene für Ebene | |
| offen | Editor außerhalb von Minecraft, 2D mit Zoom (früher Meilenstein 6) | Features setzen und einstellen |
| später | Untergrund, Bäume, Erze, Dörfer mit Stilen, Hub im Spiel | |

## 19. Umgang mit dem v1-Code

- Der bisherige Stand liegt unverändert im Branch `v1`.
- Wiederverwendbar als Algorithmen für den Zufallsmodus und für Stufen: Rauschen (`Noise`), Prioritäts-Flut und Flussbildung, Flussformung, Pfadsuche für Straßen, deterministische Tests und Prüfsummen.
- Nicht übernommen: die feste Pipeline, `Plan` als Raster-Ergebnis ohne Dokument, die Verknüpfung mit Seed als Identität, die Mod-Seite mit `PlanHolder` pro Seed.

## 20. Kompatibilitätsziele

- **Vanilla-Chunk-Format.** Blöcke liegen wie in Vanilla in 16×16×16-Abschnitten innerhalb von Säulen. Wir führen keine eigene Chunk-Speicherung und keine Würfel-Welten ein. Sie würden Vanilla-Clients und die meisten Mods ausschließen.
- **Nur Vanilla-Blöcke** und keine neuen Einträge in synchronisierten Registries (Ergebnis aus Spike 8). Vanilla-Clients können beitreten. Wer den Plan im Spiel bearbeitet, braucht eine Client-Mod (Abschnitt 23), Spieler nicht.
- **Distant Horizons und Shader-Pakete** sollen unterstützt werden.
  - Unser Generator ist eine Unterklasse von `ChunkGenerator`. Der normale Weg von Distant Horizons sollte damit funktionieren (ungeprüft).
  - Möglicher späterer Zusatz: ein Adapter-Modul für die Schnittstelle `IDhApiWorldGenerator` mit der Rückgabeart `API_DATA_SOURCES`, damit LODs direkt aus den groben Planschichten kommen. Die Schnittstelle ist laut Dokumentation versionsabhängig und kann sich ohne Ankündigung ändern, deshalb gehört sie nicht in den Kern.
  - Shader-Pakete: nur Vanilla-Blöcke. Wie sie mit unbekannten Biom-IDs umgehen, ist ungeprüft.
  - Höhe: Standard ist der Vanilla-Bereich. Hohe Welten bleiben eine Option, ihr Verhalten mit Distant Horizons und Shadern ist ungeprüft.
- **Tests:** Serverseitig automatisiert. Client-Tests (Vanilla-Client, Distant Horizons, Shader) macht der Repo-Besitzer an seinem Rechner, mit einer Testwelt und einer Checkliste von uns. In der Entwicklungsumgebung gibt es keine Grafik.

## 21. Bauen über Chunk-Grenzen und Vorgenerieren

- Der Kern ist **chunk-unabhängig**. Er rechnet in eigenen Koordinaten und Kacheln und arbeitet beim Bauen auf **Boxen**. Eine Box ist ein 16³-Abschnitt, eine Säule oder etwas Größeres. Der Adapter entscheidet und schreibt in Säulen.
- **Bau-API:** `build(box, plan, writer)` ist eine reine Funktion. Der Writer schreibt nur in die Box, es gibt keine Abfrage von Nachbarn. Das Ergebnis darf nicht von der Zerlegung abhängen. **Test:** Dieselbe Region als ein Block, als Säulen und als 16³ gebaut ergibt dieselben Blöcke.
- **Entscheiden beim Backen, zeichnen beim Bauen.** Große Features wie ein Dorf haben ihr Layout (Gebäudepositionen, Straßen, Plätze) komplett im gebackenen Plan. `build` zeichnet nur den Ausschnitt der Box. Sonst hinge das Ergebnis davon ab, welcher Chunk zuerst erzeugt wird.
- **Vorgenerieren:** Eine Aufgabe des Adapters. Er geht alle Boxen durch, die Feature-Bereiche (`bounds`) schneiden, erzeugt und speichert sie. Der Rest kommt beim Erkunden. Abschnitte ohne Feature werden einfach mit Stein gefüllt (billig, wie in v1). Vor dem Start gibt es wie beim Backen eine Schätzung (Anzahl Chunks mal Zeit), die der Benutzer bestätigt.
- Vorgenerierte Chunks sind danach festgeschrieben. Spätere Planänderungen wirken dort nicht mehr (Abschnitt 11).
- Ein Würfel-Backend wäre später nur ein anderer Adapter. Es ist nicht geplant.

## 22. Kollisionen und Ansprüche

Addieren, Maximum und Subtrahieren genügen nicht. Ein Vulkan entsteht nicht plötzlich, das Wasser muss ihm ausweichen.

- **Reihenfolge löst das meiste.** Features formen zuerst das Gelände (Vulkan). Automatisches Wasser wird danach aus der Endform abgeleitet und fließt um den Vulkan herum.
- **Ansprüche (Claims):** Ein Feature deklariert einen Raumanspruch: `exklusiv` (nichts Gleichartiges hier), `stößt ab(Tag, Abstand)` (der Vulkan stößt `water` ab) oder `reserviert`. Automatische Generatoren (Fluss, Straße, See, Dorf) lesen Ansprüche als Sperre oder Zusatzkosten in ihrer Suche. Dazu gibt es eine Abfrage der Lese-API.
- **Das betroffene Feature bestimmt, wie es ausweicht.** Der Anspruchsinhaber (Vulkan) kennt die anderen Feature-Typen nicht. Deshalb deklariert jeder Feature-Typ selbst sein Verhalten bei einem Anspruch, zum Beispiel `umleiten`, `Brücke oder Tunnel`, `abschneiden`, `nicht bauen`, mit Parametern und Vorgabe je Typ. Der Fluss wählt etwa `umleiten`, und ohne Alternative `nicht bauen`; die Straße `Brücke oder Tunnel`. Nur der Anspruch selbst (Art und Raum) kommt vom Inhaber.
- **Ansprüche sind vertikal.** Ein Oberflächen-Anspruch kollidiert nicht mit einem Untergrund-Feature (Abschnitt 14).
- **Beiträge zu Feldern:** Arten `addieren`, `Maximum`, `ersetzen mit weichem Rand`, `begrenzen`. Jeder Beitrag hat eine **Priorität** und eine **Härte** (wie stark er sich gegen Überschreiben wehrt). Bei Gleichstand entscheidet die ID.
- **Handgesetzt gegen Handgesetzt:** Das Ergebnis ist eine Warnung (Abschnitt 9) mit Begründung. Die Felder lösen den Konflikt nach Priorität und Härte.
- **Beispiel Fluss durch Vulkan:** Ein von Hand gesetzter Oberflächenfluss durch einen Vulkan bleibt im Dokument, bekommt eine Warnung und kann nur mit dem passenden Feature wirklich hindurchführen: einem **Untergrundfluss** mit erzeugter Höhle. Der Fluss versickert vor dem Vulkan und tritt dahinter wieder aus. Das ist eine Beziehung zwischen den Features. Wegen des vertikalen Anspruchs gibt es keine Kollision. Ohne dieses Feature gewinnt der Vulkan das Gelände. Der Untergrundfluss gehört zu den späteren Untergrund-Features.

## 23. Änderungen als Befehle, UI im Spiel

- Jede Änderung am Dokument (hinzufügen, verschieben, Parameter setzen, löschen) ist intern ein **Änderungsobjekt**. Das sind keine Chat-Befehle. Editor, UI im Spiel, Rückgängig, Neuberechnung geänderter Bereiche und späteres gleichzeitiges Bearbeiten laufen alle darüber.
- **UI im Spiel:** vorgesehen (Hub, Features im Raum setzen). Sie sendet die Änderungsobjekte als Paket an den Server, der die Rechte prüft. Wer die UI nutzt, braucht eine Client-Mod, Spieler ohne Mod können trotzdem beitreten. Chat-Befehle kann es zusätzlich geben (Backen, Prüfen, Bereich neu erzeugen, Feature-Info).

## 24. Versionen und Updates

- Ein Wechsel der Version mitten im Durchgang wird nicht empfohlen. Fehlerbehebungen kommen als Unterversionen und werden auf eigene Gefahr installiert.
- Dokument und gebackener Plan speichern die Version des Kerns, mit der sie erzeugt wurden. Bei Abweichung gibt es eine Warnung mit Bestätigung.
- Fehlerbehebungen sollen die Ausgabe nicht ändern. Ändert eine es doch, steht es im Änderungsprotokoll. Feste Referenzwelten mit Prüfsumme im Test fangen das auf.
- Alte Algorithmen werden nicht festgehalten.

## 25. Weitere Festlegungen

Entschieden:
- **Weltgröße:** praktisch unbegrenzt, beim Erstellen festgelegt, Ursprung (0,0) in der Mitte. Auch sehr große Welten (zum Beispiel 1 Mio. × 1 Mio. Blöcke) sind erlaubt, wenn die Hardware reicht. Die Grenze setzt nur Minecraft selbst (in den 26.3-Quellen `ABSOLUTE_MAX_WORLD_SIZE` = 29.999.984, vermutlich als Radius). Ab einer bestimmten Auslastung von Speicher oder RAM gibt es eine deutliche Warnung, dass sehr viele Ressourcen gebraucht werden (Teil der Schätzung vor dem Backen, Abschnitt 12). Jenseits des Randes liegt Meer plus Minecraft-Weltrand. Höhenbereich und Weltgröße gehören zur Weltidentität.
- **Nether und End** bleiben vorerst Vanilla. Später bekommen sie eigene Generatoren, die jeweils eigene, besondere Umgebungen erzeugen.
- **Fehler in Erweiterungen:** Beim Backen bricht der Vorgang mit einer Meldung ab. Beim Chunk-Erzeugen wird das Feature übersprungen, und der Fehler wird **im Spiel, in der Konsole und im Log** gemeldet, damit der Benutzer ihn sicher bemerkt. **Jede Fehlermeldung nennt die Erweiterung, aus der der Fehler stammt** (und Feature-Typ und -ID, soweit bekannt).
- **Determinismus-Prüfer:** bäckt zweimal (mit anderer Threadzahl und anderem JIT-Modus wie in v1) und vergleicht die Prüfsummen. Für Erweiterungsautoren und die CI.
- **Lokalisierung von Anfang an:** Alle Texte, die ein Mensch sieht (Begründungen, Meldungen, Namen von Feature-Typen, Parametern, Kategorien), sind Übersetzungsschlüssel mit Parametern. Erweiterungen bringen eigene Sprachdateien mit. Englisch ist Hauptsprache und Rückfall, dazu Deutsch und Spanisch. Maschinell erzeugte Übersetzungen werden in der Oberfläche als solche gekennzeichnet (Hinweis, dass sie von einer KI übersetzt wurden).
- **Leistung ist kein Ausschlusskriterium.** Dauert das Backen mit den gewünschten Einstellungen eine halbe Stunde oder länger, ist das in Ordnung. Zuerst muss es richtig funktionieren, optimiert wird danach. Gemessen werden trotzdem Millisekunden je Chunk, Backzeit und Speicher, damit man sieht, wo man steht.
- **Tests:** alles ordentlich testen. **Determinismus hat dabei die höchste Priorität** (zweimal, andere Threadzahl, JIT-Modi, Referenzwelten mit Prüfsumme), dazu der Box-Zerlegungstest (Abschnitt 21) und ein Prüfsatz für Erweiterungen.

Offen:
- **Sehr große Welten.** Sie sind erlaubt, werden aber von uns nicht ordentlich getestet. Das steht als Warnung beim Einstellen der Werte und vor dem Backen (zusammen mit der Schätzung). Rechenzeit von Stunden (bei 1 Mio. × 1 Mio. grob 5 Stunden bei linearer Hochrechnung der v1-Messung) ist in Ordnung, Speicher und Platz sind nach der Warnung Sache des Benutzers. Es genügt das Failsafe aus Abschnitt 12.
- **Flüsse und Wasserfluss in großen Welten.** Der Wasserfluss braucht Wissen über die ganze Karte (Senken füllen, Einzugsgebiete). Vorschlag: zuerst wie in v1 im Speicher und exakt, aber mit Kacheln und Regionen als Datenstruktur von Anfang an. Für große Welten ein **hierarchisches** Verfahren: grobes Flussnetz über die ganze Welt, danach regionale Verfeinerung mit dem groben Netz als Randbedingung. Das grobe Netz ist der Plan, das feine Gelände wird darum geformt (passt zu "Plan zuerst"). Auslagern der exakten Rechnung auf Platte (Kachelverfahren, bekannt aus der Literatur, zum Beispiel Barnes 2016 für das Füllen der Senken) nur, wenn jemand exakte Ergebnisse in riesigen Welten braucht.

## 26. Modulstruktur

- `api`: Interfaces und Datentypen ohne Logik, versioniert, anfangs instabil (0.x).
- `core`: Umsetzung, hängt von `api` ab.
- `base`: unsere eigenen Features (Gewässer, Straßen, Dorf), hängt nur von `api`. Greift `base` auf `core` zu, kompiliert es nicht. Fehlt etwas in der API, wird die API erweitert.
- `mod`: Minecraft-Adapter.
- `editor`: später.
- Zuerst sind Erweiterungen reines Java. Danach kommt eine rein datengetriebene JSON-Schicht auf derselben Registry, nur für einfache Features (zum Beispiel Zufallsfeatures, die irgendwo auftauchen sollen).

## 27. Umsetzungsstand Meilenstein 1 (Kern)

Neue Module neben dem v1-Code (`planner-core`, inzwischen entfernt, und `mod` blieben zunächst unverändert): `api` (Schnittstellen und Datentypen), `core` (Umsetzung), `base` (unsere Basislandschaft als Erweiterung, hängt nur von `api`). Kein Minecraft im Kern.

**Umgesetzt**
- Datentypen: `Feature` (alle Felder aus Abschnitt 4, Kinder und Verweise in kanonischer Reihenfolge), `PlanDocument`, `Geometry` (Punkt, Linie mit Attributen je Punkt, Polygon), `ParamValue`, `FeatureType` mit Parameter-Schema und harten Grenzen, `FieldDef`, `Stage`, `Extension`, `Registry`, Meldungen als Übersetzungsschlüssel mit Parametern und Herkunft (Erweiterung).
- **Binärformat** (`DocumentCodec`): Kennung `PWPD`, Hauptversion (2 Byte), Felder aus Tag, Länge, Inhalt, am Ende CRC-32. Unbekannte Tags bleiben auf Dokument- und Feature-Ebene erhalten. Gleicher Inhalt ergibt gleiche Bytes. Die CRC erkennt abgeschnittene und beschädigte Dateien (ohne sie wäre ein an einer Feldgrenze abgeschnittenes Dokument gültig gewesen). Eine andere Hauptversion wird abgelehnt. Schachteltiefe höchstens 16. Der Leser ist gegen zufällige Bytes gehärtet (Längenprüfung, nur endliche Zahlen).
- **Prüfsumme** des Dokuments: SHA-256 über die kanonischen Bytes.
- **Registrierung** (`ExtensionRegistry`): sortiert nach ID, unabhängig von der Ladereihenfolge. Startfehler nennen die Erweiterung: doppelte Typen, Felder oder Stufen (mit beiden Quellen), ungültige Schemata, `bound` ohne Elternteil, unbekannte `attachesTo`-Typen, Stufen mit unbekannten Feldern, Zyklen zwischen Stufen. Fehlt eine Erweiterung des Dokuments, gibt es `MissingExtensionException` mit ihrem Namen. Abfrage "welche Teile passen an ein Elternteil".
- **Stufenreihenfolge:** B läuft nach A, wenn A ein Feld schreibt, das B liest oder schreibt (bei zwei Schreibern entscheidet die ID), oder wenn B `runsAfter` A nennt. Bei Gleichstand gilt die ID. Eine Stufe darf nur Felder anfassen, die sie nennt (sonst Ausnahme).
- **Dokumentprüfung** (`DocumentValidator`): unbekannter Typ, Geometrieart, Parametergrenzen (hart), Art und Auswahl, `bound` ohne Elternteil, Teil passt nicht an Elternteil, `maxPerParent`, doppelte IDs, zu tiefe Schachtelung, Verweise auf fehlende Features, gesperrte Typen (Warnung), andere Erweiterungsversion (Warnung). Meldungen in fester Reihenfolge.
- **Raumindex** (`GridIndex`): Gitter mit 1024 Blöcken, Kinder relativ zum Anker des Elternteils (erster Punkt) in absolute Lage aufgelöst, Grenzen umfassen Einflussradius und Kinder, sehr große Features liegen in einer eigenen Liste. Ergebnisse nach ID sortiert, unabhängig von der Einfügereihenfolge.
- **Felder** (`TiledField`): Kacheln zu 256 × 256 Zellen, `float`, entstehen bei Bedarf, `fill` mit beliebiger Threadzahl. Weltkoordinaten liegen in [-Größe/2, Größe/2). Eine Welt mit 1 Mio. Blöcken Kantenlänge braucht damit keine großen Arrays.
- **Zufall:** `Hash64` (FNV-1a mit SplitMix-Endmischung) und `SplitMixRng`. Der Strom eines Features hängt nur von Seed und Feature-ID ab. Referenzwerte sind in Python unabhängig nachgerechnet.
- `PlanRunner`: prüft Erweiterungen und Dokument, baut Index und Felder, führt die Stufen aus.
- `base`: Felder `plannedworld:height` und `plannedworld:moisture` (8 Blöcke je Zelle) aus Wertrauschen, das nur Ganzzahlmischung, Addition und Multiplikation nutzt.

**Tests:** 60 Tests in `core`. Dazu laufen die Referenztests (Dokumentprüfsumme, Zufallswerte, Feldprüfsumme einer Referenzwelt, Raster) zusätzlich im Interpreter (`-Xint`), mit C1 und mit einem Kern (`testInterpreter`, `testC1`, `testOneCpu`, Teil von `check`). Gleiches Ergebnis bei 1, 2, 3, 4, 7, 8 und 16 Threads.

**Bewusst nicht in Meilenstein 1:** Kachelpyramide und Speichern der Felder (Meilenstein 2), Bedingungen und Abhängigkeiten (4), Änderungsobjekte und Neuberechnung nur geänderter Bereiche, Sprachdateien (es gibt nur die Schlüssel), Ansprüche und Kollisionen (3).

**Bekannte Grenzen:** Die Grenzen einer Linie sind ihr umschließendes Rechteck (grob, aber nie zu klein). `nextInt` hat einen vernachlässigbaren Modulo-Fehler. Der Index wird für das ganze Dokument neu gebaut.

## 28. Umsetzungsstand Meilenstein 2 (Backen, Gelände, Chunk-Generator)

**Gelände aus dem Kern** (`core/terrain`, ohne Minecraft)
- `TerrainSampler.column(x, z)` ist eine reine Funktion von Block, Feldern und Seed. Höhe aus dem bilinear interpolierten Feld plus feinem Rauschen (auf Land stärker). Temperatur und Feuchte werden vor der Biomwahl mit feinem Rauschen verschoben, der Strand ist ein Band aus Höhe, Hangneigung und Rauschen. Damit folgen Übergänge weder dem Raster noch den Chunk-Grenzen (Anforderung aus Abschnitt 13). Der Test zählt Biomgrenzen je Restklasse mod 16 und mod 8 und verlangt Gleichverteilung.
- `TerrainBuilder` baut beliebige Boxen und gibt die Blöcke spaltenweise als Läufe an ein `ColumnSink` aus. Der **Zerlegungstest** baut dieselbe Box ganz und in zufällige Teile (x, z und y geschnitten, fünf Runden) und verlangt gleiche Blöcke, jeder Block genau einmal.
- Das tiefe Gestein hängt nur von y ab (`deepBlock`), dadurch kann der Adapter ganze Abschnitte auf einmal füllen. Bedrock nur an der Unterkante, Tiefenschiefer unter y = 0.
- `base` liefert jetzt drei Felder: `height`, `moisture`, `temperature` (Temperatur sinkt mit der Höhe, Stufe `climate` läuft nach `base_fields`). Neue Erweiterungsversion 0.2.0. `PlanDocument` hat `Dimensions` (min_y, Höhe, Meeresspiegel; Vielfache von 16, Meeresspiegel innerhalb), im Binärformat als optionales Feld, nur gespeichert, wenn nicht Standard.
- `Spawn.find`: nächstes trockenes Land in Ringen um die Weltmitte.

**Backen und Speichern** (`core`)
- Ordner `<Welt>/plannedworld/plan`: `manifest.bin` (Prüfsummen von Dokument und Feldern, Dateiliste, CRC-32), `document.pwpd` (das Plan-Dokument, Abschnitt 3) und je Feld `fields/<id>.pwfd`.
- Feld-Datei: Kopf, deflate-gepackte Kacheln, Index (Stufe, Kachel, Ort, Länge), Fußzeile mit Indexort, Index-CRC und Endkennung. Eine abgeschnittene oder beschädigte Datei wird beim Öffnen erkannt.
- **Kachelpyramide:** Stufe 0 ist das Feld, jede weitere fasst 2 × 2 Zellen zum Mittelwert zusammen, bis die Seite in eine Kachel (256 Zellen) passt. Für die Karte im Editor.
- `BakedPlan` öffnet und prüft (Verzeichnis-CRC, Dokument gegen die Prüfsumme im Verzeichnis, Dateikopf gegen Dokument), liest Kacheln bei Bedarf mit LRU-Zwischenspeicher, thread-sicher. `verifyDeep` vergleicht die Feld-Prüfsumme aller Kacheln (für Tests und ein späteres Prüfwerkzeug).
- **Failsafe** (`PlanBaker`): vorher Schätzung von Speicher und Platz, bei zu wenig Heap (Standard: 60 % des maximalen Heaps) oder Platz wird **vor dem Start abgelehnt** (`BakeRejectedException`, nichts verändert). Gebacken wird in `<plan>.baking`, danach Austausch in zwei Verschiebungen (alter Plan nach `.old`, neuer an die Stelle, erst dann löschen). Bei Fehler, Abbruch, Out-of-Memory oder ungültigem Dokument wird der Nachbarordner gelöscht, ein vorhandener Plan bleibt unverändert. Ein nach einem Absturz liegengebliebener Zustand wird beim nächsten Start aufgeräumt (`.old` wird zum Plan, wenn das Ziel fehlt).
- **Grenze:** Die Felder entstehen vollständig im Speicher. Sehr große Welten werden deshalb durch die Schätzung abgelehnt. Ein streamendes Backen kommt mit dem Editor-Meilenstein.

**Mod** (nur noch der Adapter)
- `PlanProvider` lädt `<Welt>/plannedworld/plan` oder backt dort einen Standard-Plan aus dem Welt-Seed (Weltverzeichnis über `SERVER_STARTING`). Ein vorhandener, aber nicht lesbarer Plan wird **nie** stillschweigend ersetzt: die Welt startet nicht, Log und Meldung nennen Ursache und Ordner. Fehlt eine Erweiterung des Dokuments, steht ihr Name in der Meldung.
- `PlannedChunkGenerator` baut mit dem `TerrainBuilder`, ohne Vanilla-Noise, Carver, Dekoration (`applyBiomeDecoration` ist leer) und Strukturen (keine Struktursets). Ganze tiefe Abschnitte werden aus einem vorgebauten Behälter kopiert. Heightmaps `OCEAN_FLOOR_WG` und `WORLD_SURFACE_WG` aus der Spalte. `getBaseHeight`/`getBaseColumn` aus derselben Spalte.
- `PlanBiomeSource` fragt das Biom je Viertelblock-Spalte aus dem Kern ab, mit kleinem Zwischenspeicher je Thread (Minecraft fragt dieselbe Spalte für jede Höhenstufe ab, im hohen Preset mehr als tausendmal je Chunk). Die Liste im Preset muss alle Biome von `BiomeRules.ALL` enthalten, sonst bricht der Start mit der Liste der fehlenden Biome ab.
- Entfernt: v1-Planer im Mod (`PlanHolder`, Dorf-Strukturplatzierung, Struktur-Set `villages`, Testbiom `test_meadow`). `planner-core` wurde danach aus dem Repo entfernt (letzter Stand: siehe `docs/archive/README.md`). Der Mod bündelt `api`, `core` und `base` als Jar-in-Jar.

**Tests**
- `core`: 80+ Tests (Dokument, Registrierung, Stufen, Felder, Speicher, Gelände). Pyramide, Rundreise Speichern/Laden (Werte und Prüfsummen gleich), Abbruch, ungültiges Dokument, zu große Welt, liegengebliebene Ordner, abgeschnittene und beschädigte Dateien, fremdes Dokument, parallele Lesezugriffe mit kleinem Zwischenspeicher.
- Referenzwerte für Felder **und Gelände** (Spalten-Prüfsumme) laufen zusätzlich im Interpreter, mit C1 und mit einem Kern.
- Dedicated Server (Container, kein Grafik-Client): Welt wird gebacken (16384 Blöcke, rund 3 s), 1024 Chunks erzeugt, Draufsicht zeigt glatte Küste ohne Chunk-Raster. Neustart lädt den Plan ohne neu zu backen (gleiche Prüfsumme, gleicher Spawn). Der Vanilla-Protokoll-Client tritt bei und erhält Chunks. Hohes Preset erzeugt 256 Chunks ohne Fehler.

**Bewusst nicht in Meilenstein 2:** Vorgenerieren (ohne Features nichts zu tun, bleibt Sache von Distant Horizons und `forceload`), Gewässer und Straßen (3), Tests mit echtem Client, Shadern und Distant Horizons für das neue Gelände (macht der Repo-Besitzer), Gelände in der Höhe des hohen Presets skaliert noch nicht mit der Höhe.

## 29. Umsetzungsstand Meilenstein 3 (Features: Hügel, Gewässer, Straßen)

**Erweiterungs-Schnittstelle (`api`)**
- `FeatureType` bekommt einen `TerrainShaper` (Formfunktion), Ansprüche (`ClaimSpec`: Tag, Abstand fest oder aus einem Parameter) und Antworten darauf (`ClaimResponse` `WARN` oder `SKIP`, Abschnitt 16 Punkt 15), dazu die Wirkweite (`influence`, fest oder aus einem Parameter), die den Raumindex bestimmt.
- Ein Shaper sieht `ShapeContext`: Grundhöhe und bisherige Geländehöhe, `contribute(x, z, Contribution)`, `setWater`, `setSurface`, Schutz einer Zelle, Wasserspiegel, Attribute anderer Features (z. B. `level` eines Sees), Zufall je Feature, Meldungen. Beiträge sind `REPLACE`, `ADD`, `MAX` oder `MIN` mit Gewicht und **Härte**.
- Alle Schreibzugriffe eines Features landen zuerst in einem Puffer und werden **nur bei Erfolg** übernommen. Wirft der Shaper, ist das Feature gar nicht im Gelände, die Meldung `shape.failed` nennt Erweiterung, Typ und ID (Abschnitt 16 Punkt 14).
- `Blocks` wanderte von `core` nach `api` (Belag der Straße). `FieldDef` hat `sparse`.

**Feine Schichten (Felder)**
Fünf Felder mit **einer Zelle je Block**, nur dort in Kacheln gespeichert, wo Features wirken (`sparse`, Kachel 64 × 64, Standardwert sonst): `terrain_target`, `terrain_weight`, `terrain_protect`, `water_level`, `surface`. Die Dateien haben Format 2 (Byte `sparse` im Kopf), gebacken wird mit Schätzung nach Fläche der Feature-Grenzen. Eine Zelle je Block war nötig, weil Uferkamm und Wasserrand auf den Block genau sitzen müssen (Wasser läuft sonst über).

**Reihenfolge und Mischung (`ShapeStage`)**
- Features in Reihenfolge **Priorität absteigend, dann ID**. Jedes Feature malt über das bisherige Gelände: `Gelände' = Gelände · (1 − w) + Ziel · w`.
- **Schutz** (`terrain_protect`) hält spätere Beiträge ab. Ein weicher Beitrag (Härte < 1) wird um den Schutz der Zelle geschwächt, ein harter (Wasserrinne, Uferkamm; Härte 1) setzt sich gegen weichen Schutz durch und wird nur von vollem Schutz (1) abgewiesen. Damit kann ein Fluss durch den weichen Rand eines Sees laufen, aber niemand baut in dessen Rinne oder Kamm.
- Der Sampler skaliert das Feindetail mit `1 − Schutz`: Wasserrinnen, Kämme und Fahrbahnen sind glatt.
- **Ansprüche** werden vor dem Formen geprüft (Abstand der Geometrien). `WARN` meldet `claim.violation`, `SKIP` lässt ein **generiertes** Feature weg (`NOT_GENERATED`, `claim.skipped`), von Hand gesetzte werden nur gemeldet.

**Feature-Typen der Erweiterung `plannedworld:base` 0.3.0**
| Typ | Geometrie | Wichtige Parameter (Standard) | Tags | Priorität |
| --- | --- | --- | --- | --- |
| `hill` | Punkt | `radius` 10–600 (150), `height` −150–300 (40) | `landform`, Anspruch auf `water` im Abstand 0,6 × Radius | 40 |
| `lake` | Punkt | `radius` (40), `depth` (6), `bank_width` (8), `irregularity` (0,25) | `water`, `water_source`, `water_sink` | 30 |
| `spring` | Punkt | `radius` (3), `depth` (2), `bank_width` (5) | `water`, `water_source` | 30 |
| `river` | Linie | `width` (8), `depth` (3), `bank_width` (6), `max_gradient` (0,12), `max_fill` (6), `max_cut` (30), `anchor_distance` (30) | `water` | 20 |
| `road` | Linie | `width` (4), `surface` (`dirt_path`, `gravel`, `cobblestone`), `max_grade` (0,3), `bank_width` (5) | `road` | 10 |

- **See und Quelle** (`PoolShaper`): Becken mit unregelmäßigem Rand (drei Oberschwingungen, Zufallsstrom des Features, `StrictMath`). Der **Wasserspiegel ist der niedrigste Punkt des Randes**, Wasser kann dort nicht überlaufen. Er steht als Attribut `level` für Flüsse bereit.
- **Fluss** (`RiverShaper`, Abschnitt 16 Punkte 19 und 20): Anfang und Ende brauchen Anschlüsse (`water_source`/`water_sink` im `anchor_distance`, oder das Meer am Ende), sonst Warnung (`river.no_start_anchor`, `river.no_end_anchor`). Der Spiegel **fällt nur**, höchstens `max_gradient` je Block (Stufen von einem Block werden akzeptiert). Folgt das Gelände nicht, wird eingeschnitten (Meldung `river.deep_cut` ab `max_cut`) oder der Damm auf höchstens `max_fill` begrenzt und das Wasser fällt steiler (`river.steep`). Liegt das Ende höher als der Anfang, meldet `river.uphill` und der Fluss fällt nicht unter den Anfang. Im Randbereich des Ziel-Gewässers liegt der Fluss auf dessen Spiegel (der Spiegel davor fällt mit dem erlaubten Gefälle darauf zu).
- **Kein Überlaufen (hartes Prinzip):** Der Kamm liegt auf `Spiegel − 1`, direkt neben dem Wasser. Am Rand einer Spiegelstufe nimmt das Ufer den höchsten Spiegel der Nachbarschaft. Der Test `noDryColumnNextToWaterIsLowerThanTheWaterSurface` prüft über mehrere Seeds, dass **keine trockene Spalte neben Wasser niedriger als die Wasseroberfläche** liegt (das war der Fehler von v1: dort liefen Flüsse über und waren einen Block tief).
- **Straße** (`RoadShaper`): folgt dem Gelände mit begrenzter Steigung (Vorwärts- und Rückwärtsdurchlauf), Fahrbahn quer eben, Böschung weich. Wasser hat Vorrang: Wo eine Straße einen Fluss kreuzt, bleibt das Wasser, die Straße setzt dort keinen Belag in die Rinne (Furt). Brücken sind Sache einer späteren Erweiterung.
- **Hügel**: Beitrag `ADD` mit glockenförmigem Gewicht. Negative Höhe gibt eine Senke.

**Sampler und Biome**
- `TerrainSampler` liest die fünf Schichten (nächste Zelle ohne Interpolation), mischt Zielhöhe mit der Grundhöhe, nimmt den Wasserspiegel aus `water_level` (nie unter dem Meeresspiegel) und den Belag aus `surface`. Spalten unter einem Binnenwasserspiegel bekommen `minecraft:river` (`minecraft:frozen_river` bei Kälte) und Sand oder Kies als Grund. Seen haben ebenfalls das Biom Fluss (ein eigenes See-Biom kommt später).
- Spawn meidet Wasser.

**Textformat (Entwicklerwerkzeug bis zum Editor)**
`DocumentText` (`core`) liest und schreibt das Dokument als Text (siehe `docs/example-plan.txt`). Der Mod liest `<Welt>/plannedworld/plan.txt`, **wenn noch kein gebackener Plan existiert**, sonst gilt der gebackene Plan. Fehler im Text brechen den Start mit Zeilennummer ab, es wird nie stillschweigend der Standard genommen. Ohne `world`-Zeile gelten Größe, Höhen und Seed der Welt, ohne `extension`-Zeilen alle geladenen Erweiterungen.

**Tests**
- `ShapeTest`: Überlaufprinzip (sieben Seeds), Spiegel fällt entlang des Flusses, Warnung ohne Anschlüsse, Anspruch von Hügeln auf Wasser, Straßenbelag und Steigung, Wasser bleibt an der Furt, Prüfsumme der geformten Welt (fest, auch im Interpreter, mit C1 und mit einem Kern), gleiche Felder bei beliebiger Threadzahl, Backen und Wiederöffnen liefern dieselben Spalten, Textformat Rundreise.
- Dedicated Server (Container): Plan aus `plan.txt` gebacken, 512 Chunks erzeugt, Draufsicht zeigt See mit unregelmäßigem Rand, Fluss in den See mündend, Straße mit Belag und Furt.

**Bewusst nicht in Meilenstein 3:** automatisches Umleiten von Flüssen, Brücken, Wasserfälle als eigene Form (Stufen nur über das Gefälle-Limit samt Warnung), Zufallserzeugung (5), Lokalisierungsdateien für die Meldungsschlüssel (die Schlüssel stehen im Code, Texte kommen mit der Oberfläche), Strände und Sumpf an Ufern, Test mit echtem Client.

## 30. Umsetzungsstand Meilenstein 4 (Bedingungen, Abhängigkeiten, Teile und Plätze)

Der Stand steht in der englischen Datei `docs/milestone-4.md` (neue Dokumente sind englisch, siehe `CLAUDE.md`). Kurz: Bedingungen (`Condition`, mit `all`, `any`, `not`), Abhängigkeiten (`needs`, Erzeugen wenn fehlt) und Plätze (Elternteil legt sie aus, Kind braucht eine Parzelle) laufen in der Kernstufe `plannedworld:resolve`. Erstes Beispiel: Dorf, Markt und Schmied in der Erweiterung `plannedworld:base` 0.4.0. Abweichungen vom Entwurf: Bedingungen sehen das Eingabedokument (ohne erzeugte Features), Plätze sind Kreise, `Stage.observesFields()` ist neu (Stufen lesen einen Zustand an ihrer Stelle, ohne auf alle Schreiber zu warten), die Auflösung wird noch nicht mit dem gebackenen Plan gespeichert.

## 31. Umsetzungsstand Meilenstein 5 (Zufallsmodus)

Der Stand steht in der englischen Datei `docs/milestone-5.md`. Kurz: Ein Dokument im Zufallsmodus (`random on`) bekommt beim Backen Features von den Generatoren der Erweiterungen (`FeatureGenerator`, Phasen, Rejection Sampling mit den Gewichten der Bedingungen). Das Ergebnis ist ein normales Dokument mit Ursprung `generiert` und wird mit dem Plan gespeichert; `generated.txt` zeigt es zum Lesen. Ohne `plan.txt` ist der Zufallsmodus an. Erste Generatoren in `plannedworld:base` 0.5.0: Hügel, Seen (Phase 0) und Dörfer mit Schmied (Phase 1). Nicht dabei: Flüsse und Straßen, Biom-Bedingungen, Einstellungen im Dokument.

## 32. Umsetzungsstand Meilenstein 6a (Plan-Karte)

Der Stand steht in der englischen Datei `docs/plan-map.md`. Kurz: Die Mod bekommt einen optionalen Client-Teil. Mit der Taste M öffnet sich eine Vollbild-Karte des Plans (Terrain als Kacheln aus dem `TerrainSampler`, ohne dass Chunks existieren, dazu alle Features mit Status, Auswahl, Rechtsklick-Menü mit Teleport). Die Daten kommen über eigene Pakete vom Server (Kern: `PlanRaster`, `MapFeatures`, `MapGeometry`; Mod: `MapPayloads`, `MapServer`; Client: `PlanMapScreen`). Vanilla-Clients sind nicht betroffen: Der Server schickt nur auf Anfrage eines Clients mit Mod. Die Karte braucht Berechtigungsstufe 2. 
## 33. Umsetzungsstand Meilenstein 6b (Overlay in der Welt)

Auch hier steht der Stand in `docs/plan-map.md`. Kurz: Die Taste O schaltet ein 3D-Overlay um. Bounds, Formen, Plots (Kreis), eine Säule am Ankerpunkt und die Beschriftung der Features werden in der Welt gezeichnet, dem Gelände folgend und nur in der Nähe der Kamera (192 Blöcke, höchstens 4000 Abtastpunkte je Bild). Gezeichnet wird mit den Vanilla-Gizmos über das Fabric-Ereignis `BEFORE_GIZMOS`, also ohne eigene Render-Pipeline. Die Pfadgeometrie liegt rein im Kern (`OverlayPath`) und ist getestet. Daten und Berechtigung sind die der Karte (Stufe 2). Die Zeichnung selbst ist in dieser Umgebung nicht prüfbar (kein grafischer Client).

## 34. Umsetzungsstand Meilenstein 7 (Feld-Ansichten)

Der Stand steht in der englischen Datei `docs/field-views.md`. Kurz: Zum Debuggen zeigt der Client jedes Feld und jeden abgeleiteten Wert zweifach, **wie der Plan es speichert** und **wie das Terrain es tatsächlich benutzt** (nach dem Mischen mit den Features und mit dem feinen Rauschen). Der Kern bekommt `TerrainSampler.probe` (alle Zwischenwerte; `column` nutzt denselben Code, die Welt bleibt gleich) und das Paket `core.layers` (14 Ebenen, Farbskalen, Kacheln und Umgebungswerte). Im Client schaltet **J** ein Seitenpanel (Plan und tatsächlich, je zehn Werte von Maximum bis Minimum mit Farbe, bei Kategorien die Anteile, dazu alle Ebenen an der Position), **.** und **,** wechseln die Ebene, und auf der Karte liegt die gewählte Ebene als Overlay (Liste links, Plan oder tatsächlich). Die Ebene `biome_rule` zeigt, welche Regel das Biom gewählt hat. Rechte wie bei der Karte (Stufe 2).

## 35. Umsetzungsstand Meilenstein 8a (Kontinente im Plan, glatte Basishöhe)

Der Stand steht in der englischen Datei `docs/milestone-8a.md`, der Entwurf in `docs/terrain-redesign.md`. Kurz: Land kommt jetzt aus dem Plan. Das Feature `plannedworld:continent` ist ein Polygon, dessen Rand die Küste ist; das Feld `plannedworld:coast_distance` (32 Blöcke je Zelle) hält die vorzeichenbehaftete Küstendistanz (Land positiv, auf ±1024 begrenzt). Die Basishöhe ist ein glattes Profil über dieser Distanz (Schelf bis 700 Blöcke, Ebene 12 Blöcke über dem Meer); das große Rauschen entfällt, Relief kommt von Features. Ohne Kontinent gilt ein impliziter, abgerundeter Kontinent mit Abstand zum Weltrand. Nebenbei: Hash-Fehler in `TiledField` behoben (Planlauf bei 65536 Blöcken 194 s auf 56 s), Polygon-Lücken geschlossen (Abstand, Enthaltensein, Selbstüberschneidung). Alle Referenzwerte haben sich geändert. Generierte Kontinente folgen in 8b (Blobzahl wächst mit der Weltgröße).

## 36. Umsetzungsstand Meilenstein 8b (generierte Kontinente)

Der Stand steht in der englischen Datei `docs/milestone-8b.md`. Kurz: Im Zufallsmodus erzeugt der Generator `plannedworld:continents` (Phase 0) die Kontinent-Polygone: wachsende Blobs auf einem festen 512×512-Gitter (Ring aus Wasserblobs am Weltrand, Mindestanteil Land 30 % über einen Beschleunigungsfaktor der Landblobs), Kontur per Marching Squares mit feinem Detail und Douglas-Peucker. Die Blobzahl wächst mit der Weltgröße (16 bei 16384 Blöcken). Von Hand gesetzte Kontinente ersetzen die generierten. Hügel, Seen und Dörfer laufen deshalb eine Phase später (1 und 2). Nicht gemacht: Einstellungen im Plan (Dokument hat keinen Platz dafür, Formatentscheidung offen), Kontinent-Höhe je Kontinent.

## 37. Umsetzungsstand Meilenstein 9a (Stufen, Gebiete, Abhängigkeitsrichtung)

Der Stand steht in der englischen Datei `docs/milestone-9a.md`. Kurz: Ein Featuretyp kann eine **Stufe** (`tier`) nennen (1 Kontinent, 2 Landform, 3 Detail, 4 Siedlung, 5 Netz); die Generator-Phasen folgen daraus (Kontinente 0, Details 2, Siedlungen 3; Phase 1 bleibt für die Landformen frei). Die Registry prüft beim Start, dass ein Typ nur Typen derselben oder einer gröberen Stufe braucht und ein Teil nicht gröber ist als sein Elternteil. Punkt-Features ohne eigenen Elternteil bekommen in der Auflösung das **Gebiet**, das sie enthält (spezifischstes Polygon einer gröberen Stufe, im Ozean keines); fällt das Gebiet weg, fällt das Feature mit weg (handgesetzte bleiben mit Warnung). Das Dokument bleibt unverändert, die Zuordnung steht in `resolved.bin`.

## 38. Umsetzungsstand Meilenstein 9b (Landformen)

Der Stand steht in der englischen Datei `docs/milestone-9b.md`. Kurz: Neue Polygon-Typen der Stufe 2 (`mountains`, `plateau`, `water_area`, `plain`) und die Felder `landform` (Klasse je Zelle) und `landform_height` (Höhenaufschlag). Die Wirkung steckt in der groben Basishöhe (weiche Rampen, ca. 280 Blöcke breit; erhöhte Landformen blenden zur Küste aus), nicht in feinen Formstufen-Schichten, weil sonst Gigabytes an Speicher nötig wären. Im Zufallsmodus teilt der Generator `plannedworld:landforms` (Phase 1) jeden Kontinent per Wachstum in Regionen (Gebirge 30 %, Plateau 10 %, Wasserfläche 10 %, Ebene 50 % ohne Polygon). Hügel, Seen und Dörfer bekommen die Landform als Gebiet. Nicht gemacht: Ansprüche der Ebene, Einstellungen im Dokument, Kartenumrisse (nur die Ebene zeigt sie).

## 39. Plots als allgemeiner Mechanismus (umgesetzt in Meilenstein 9c, Stand in `docs/milestone-9c.md`)

Stand der Abstimmung vom 10.12.2026. Anlass: Ein Gebirge am Rand eines Kontinents soll entweder weich ins Meer auslaufen oder als Steilküste enden. Die Entscheidung soll nicht im Gebirge fest verdrahtet sein, sondern an Stellen fallen, die das Gebirge anbietet. Heute gibt es Plots nur als Kreise im Elternteil (Abschnitt 8), die ein Kind anfordert und ein Provider-Code im Elternteil vergibt.

**Grundsätze**
1. **Ein Plot ist ein Feature** mit Polygon-Geometrie, eigenem Typ, ID und Herkunft (von Hand oder generiert). Plots stehen im Plan-Dokument, sind auf der Karte sichtbar und von Hand setz-, verschieb- und löschbar. Bisher werden sie erst in der Auflösung berechnet.
2. **Jedes Feature kann beliebig viele Plots anbieten.** Plots im selben Elternfeature dürfen sich nicht überlappen. Kinder legen eigene Plots an, die mit dem Plot ihres Elternteils überlappen dürfen. Eine Obergrenze pro Feature schützt vor Ausufern.
3. **Plot-Typen werden getrennt deklariert**, wie Feature-Typen. Ein Plot-Typ nennt: in welchen Feature-Typen er vorkommen darf, unter welchen Bedingungen er entsteht, seine Form, die Füllwahrscheinlichkeit (Gewicht aus dem Seed) und Abstände.
4. **Form:** Kreis, Viereck (mit Drehung), geschlossener Pfad und Blob-Wachstum. **Intern ist alles ein Polygon**, es gibt nur diese eine Datenstruktur. Die Definition bleibt im Plan, damit man sie ändern kann: Kreis (Mittelpunkt, Radius), Viereck (Mittelpunkt, Größe, Drehung), Pfad (Eckpunkte), Blob (Ursprung, Wachstumsgeschwindigkeit, Seed und weitere Werte). Ein verschobener Blob wächst neu und kann dabei an seiner Umgebung eine andere Gestalt bekommen; er wird nicht starr verschoben.
5. **Plots entstehen durch Bedingungen auf dem Elternfeature.** Eine Bedingung liefert hier einen Bereich, nicht nur Ja/Nein für einen Punkt: Sie wird entlang des Randes oder im Inneren auf einem Raster ausgewertet, zusammenhängende Treffer werden zusammengefasst, und daraus werden Plots geschnitten oder (bei Blobs, begrenzt auf diesen Bereich) gewachsen. Beispiel: "Gibt es am Kontinent einen Übergang zu Meer?" Wenn ja, entstehen dort Küsten-Plots. Plot-Typen können weitere Abfragen haben, die festlegen, wo sie existieren dürfen.
6. **Füllen:** Feature-Typen geben an, in welche Plot-Typen sie passen. Mehrere Kandidaten bewerben sich mit ihren Bedingungen und Gewichten, die Reihenfolge ist fest (Priorität, dann ID). Ein Plot nimmt genau ein Feature auf. Ein Plot kann leer bleiben (Füllwahrscheinlichkeit). Das Kind ist Teil des Plots.
7. **Verbrauchs-Flag:** Ein Feature-Typ gibt an, ob er einen Plot verbraucht. Eine Klippe verbraucht den Küsten-Plot und schließt die weiche Küste dort aus. Ein Modifier, der nichts verbraucht (zum Beispiel ein Strand davor), liegt auf einem eigenen Plot, den das Feature selbst anlegt, oder frei. Ein Feature kann einen Plot in voller Größe selbst anlegen und darin ein weiteres Feature aufnehmen.
8. **Modifier und Shaper hängen nicht am Elternteil**, sie sind frei von der Hierarchie und sehen die Umgebung (Felder, Ansprüche, andere Features). Ein Modifier kann ein eigener Feature-Typ sein; sein Shaper bleibt Code am Typ.
9. **Siedlungsplaner:** Städte brauchen zusätzlich eigene Planungslogik (Abstände zwischen Plots, Straßenverlauf, Platzwahl). Er baut auf diesem Mechanismus auf und ist nicht Teil des ersten Umbaus.

**Folgen und offene Punkte**
- Die Plot-Generatoren laufen vor dem Backen und speichern die Plots im Dokument. Das Dokument wird größer. Reihenfolge der Phasen: Plot-Erzeugung nach dem Elternfeature und vor den Füllern.
- Bestehende Verbraucher des Kreises müssen umgestellt werden: Einebnen des Geländes (`PlotStage`), Dorf, Markt und Schmied (`VillagePlots`), Hologramm, Overlay, Speicherung in `resolved.bin`.
- Neu nötig: Überlappungsprüfung Polygon gegen Polygon (`GeometryMath`), Bedingungen mit Bereichsergebnis, Plot-Registry.
- **Zirkel bei der Küste (überholt durch Abschnitt 41, Terraforming-Runde):** Die weiche Küste liegt heute in der groben Basishöhe, die früh berechnet wird, die Plots entstehen später. Entscheidung: Die harte Kante (Klippe) wirkt erst in den feinen Feldern nach den Plots (Formstufe). Die grobe Basishöhe muss am Gebirgsrand schon steil genug sein. Parameter `coast_fade` am Gebirge (0 bis 400 Blöcke, heute fest 400) steuert, wie weit die grobe Höhe zur Küste ausblendet.
- **Reihenfolge:** Zuerst der Plot-Mechanismus (Meilenstein 9c), das Dorf wird darauf umgestellt. Danach die Klippe und die weiteren Detail-Typen (Grat, Vulkan, Schlucht), danach der Siedlungsplaner.

**Festgelegt am 10.12.2026 (ersetzt die offenen Punkte)**

*Bedingungen.* Es gibt keine neue Art von Bedingung. Ein Plot-Typ nennt Abfragen (`where`), dieselben Bedingungen wie bei Feature-Typen (zum Beispiel `near_water` bei der Schmiede). Der Kern wertet sie auf einem Raster im Elternfeature punktweise aus (`ConditionContext.x()/z()` ist die Kandidatenposition). Wo alle zutreffen, ist Platz. Zusammenhängende Treffer bilden einen Bereich; daraus wird je nach Form ein Plot geschnitten oder gewachsen. Wie bei den Haus-Prototypen legt der Plot-Typ also indirekt über seine Abfragen fest, wo er existieren darf. Neue Abfragen (zum Beispiel "Land mit Meer in Reichweite") entstehen mit den Typen, die sie brauchen.

*Mengen.* Ein Plot-Typ legt so viele Plots an, wie in den Bereich passen. Er kann begrenzen: `count min/max` (absolut pro Elternfeature), `cover min/max` (Anteil der Fläche, in der alle Abfragen zutreffen, den die Plots belegen dürfen, 0 bis 1) und `gap` (Mindestabstand; 0 heißt dicht an dicht, ein großer Wert weit verstreut). Zu wenige Plots sind eine Warnung (wie bei `must_have`), kein Fehler. Eine feste Obergrenze des Kerns gibt es nicht; wer viele Plots auf engem Raum will, setzt `gap` klein und `count` hoch, und umgekehrt.

*Plot-Typen* sind Code in der Erweiterung (Builder, wie Feature-Typen): erlaubte Eltern-Typen (`in`), `where`, Form (`circle`, `rect`, `path`, `blob`), `size` (Spanne der Zielfläche für gewachsene Plots), `count`, `cover`, `gap`, `fill` (Füllwahrscheinlichkeit). Ein Feature-Typ nennt mit `fitsPlot` die Plot-Typen, in die er passt, und mit `consumesPlot`, ob er den Plot verbraucht.

*Textformat.* Das Dokument enthält nur Plot-Instanzen, als normale `feature`-Einträge mit Plot-Typ, `in=<Elternfeature>` und einer Form-Zeile. Koordinaten sind Weltkoordinaten (ein Gebirge hat keinen sinnvollen Anker):
```
feature alps/p1 plannedworld:coast_plot in=alps generated=plots
  blob -2400 -1200 speed=1.0 seed=123 size=40000
feature alps/p2 plannedworld:coast_plot in=alps
  circle -2000 -1800 r=60
feature alps/p3 plannedworld:coast_plot in=alps
  rect -1500 -2000 w=120 d=80 rot=30
feature alps/p4 plannedworld:coast_plot in=alps
  path
  v -2400 -1000
  v -2200 -1000
  v -2200 -900
feature alps/cliff1 plannedworld:cliff in=alps/p1
```
Die Form-Zeile hält die Definition; das Polygon rechnet der Kern daraus und speichert es beim Backen. Blob: Ursprung, Wachstumsgeschwindigkeit, Seed und Zielfläche `size` (Blöcke²); er wächst nur dort, wo alle Abfragen des Typs zutreffen, nicht in andere Plots, und hört bei `size` oder am Rand des Bereichs auf. Die Zielfläche kommt aus der Spanne des Plot-Typs (gewürfelt aus dem Seed) und kann im Plan überschrieben werden. `generated=plots` ist der Plot-Generator des Kerns; ohne `generated=` ist der Plot von Hand gesetzt und bleibt immer. Ein Feature mit `in=<Plot>` liegt in diesem Plot.

*Umsetzung (10.12.2026).* Der Plot-Generator und der Füller liegen im Kern (`core.plots`, IDs `plannedworld:plots_tier<N>` und `..._fill`), die Plot-Typen für das Dorf in `base`. Zusätzlich zu den oben genannten Werten hat ein Plot-Typ ein `bias` (`ANY`, `INNER`, `OUTER`: so nah am Anker des Elternteils wie möglich, zuerst der Anker selbst, oder so weit weg wie möglich). Im Text ist `size=` beim Blob Pflicht. Der Anker eines Plot-Polygons ist der Ursprung seiner Form, Kinder eines Plots (`at 0 0`) liegen also in der Mitte. Der alte Kreis-Plot samt Provider ist entfernt; von Hand gesetzte Kinder brauchen von Hand gesetzte Plots, und der Kern legt keine Features mehr an (`createIfMissing` entfällt, `needs` suchen im ganzen Ort: dem nächsten Elternteil, das kein Plot ist).

## 40. Wunschlisten, Schematics, Ports und Straßennetz (Entwurf, noch nicht umgesetzt)

Stand der Abstimmung vom 16.12.2026. Anlass: Siedlungen sollen aus Bausteinen bestehen (Haus, Tor, Brücke), die als Blockdaten vorliegen; ein Dorf soll ein stimmiges Gesamtbild haben (Schmied, Markt, Farmen); Dörfer sollen durch ein Straßennetz verbunden sein. Alles baut auf Abschnitt 39 (Plots als Features) auf. **Nichts davon ist umgesetzt.** Wo ein Punkt noch nicht abgenommen ist, steht "Vorschlag".

### 40.1 Wunschlisten (wants)

- **Jedes Feature kann Wünsche haben:** "ich will mindestens N bis M Features von diesem Typ (oder dieser Kategorie) unter mir". Ein Kontinent wünscht sich 3 Siedlungen, 5 Flüsse, 1 Schlucht; ein Dorf Schmied, Markt, Farmen. Die Kinder haben wieder eigene Wünsche. Es gibt keinen Zirkel, weil ein Feature nur Typen einer höheren Stufe als Kinder haben darf (Abschnitt 37); die Phasen laufen schon von oben nach unten.
- **Ein Wunsch** nennt das Ziel (Typ-ID oder `tag:<tag>`), `min`, `max` (absolut; "je km²" kommt bei den freien Zielen), optional `chance` (Wahrscheinlichkeit, damit ein Wunsch auch 0 sein kann) und `required` (Pflicht). Textformat: `want <Ziel> [count=N | min=N max=M] [chance=P] [required]` (umgesetzt). **Die Wünsche der Typen nennen Tags,** keine Typen, damit eine andere Erweiterung einen Markt oder eine Schmiede in einem anderen Style liefern kann.
- **Menge ist durch den Platz begrenzt**, wenn generiert wird. Wer weniger findet als `min`, bekommt eine Warnung (wie `plots.too_few`). **Pflicht** heißt nur: dieser Wunsch bekommt als erster Platz. Scheitert er trotzdem, bleibt das Elternteil bestehen, denn ein Elternteil hängt nie von einem danach erzeugten Kind ab. Von Hand eingetragene Wünsche, die nicht aufgehen, geben ebenfalls nur eine Warnung.
- **Bestand zählt:** Von Hand gesetzte oder früher erzeugte Features des Ziels zählen zum Wunsch.
- **Zwei Ebenen:** Der Typ nennt einen Standard (Code der Erweiterung, wie `radius` und die Bedingungen am Typ). Das einzelne Feature im Dokument kann ihn ändern. **Zusammenführen pro Ziel:** Ein Eintrag im Dokument ersetzt den Eintrag desselben Ziels, alle anderen Standard-Einträge bleiben. Beispiel: Standard Markt 0 bis 1, Farmen 2 bis 5, Schmied 0 bis 1; das Dokument sagt "Farmen 8"; Ergebnis Markt 0 bis 1, Farmen 8, Schmied 0 bis 1.
- **Reihenfolge:** Pflicht zuerst, dann Priorität (höher zuerst), dann ID. Die Wünsche eines Features werden in der Phase seiner Kinder erfüllt.
- **Verhältnis zu den Dichte-Generatoren:** Die Wunschliste ist das garantierte Minimum, die Dichte-Generatoren (Dörfer je km² und ähnliche) liefern optional mehr. Zwei Wege für dasselbe Ziel vermeiden wir: der feste Schmied im Dorf-Generator geht in die Wunschliste des Dorfs auf.
- **Verhältnis zu `need`:** Ein `need` ist eine Abhängigkeit zwischen Geschwistern ("Schmied braucht eine Quelle für Handel"), ein Wunsch eine Forderung des Elternteils. Beides bleibt. `need` bekommt **Alternativen** (Typen oder Tags, zum Beispiel `trade`: Markt, Mine, später fahrender Händler).
- **Ersetzen statt löschen:** Der Füller (Abschnitt 39) prüft das `need` schon bei der Kandidatenwahl. Ein Kandidat, dessen `need` nicht erfüllbar ist (keine Quelle vorhanden oder weiter vorn in der Reihenfolge geplant), fällt aus; der Plot geht an den nächsten Kandidaten. Quellen werden über die Priorität zuerst gefüllt. Eine von Hand gesetzte Schmiede ohne Quelle bleibt mit Warnung. Bleibt eine generierte Schmiede danach doch ohne Quelle, entfällt sie wie bisher.

- **Features ohne Ort (Anfragen).** Parameter sind schon optional (Standardwerte des Typs); für den **Ort** gilt das künftig auch: ein Feature ohne `at`, `area` oder `line` ist eine **Platzierungsanfrage** ("irgendwo ein Dorf mit Schmiede"). Der Generator sucht den Ort anhand der bedingungen des Typs und so, dass die Pflicht-Wünsche des Features Platz haben (mehrere Orte probieren). Die Anfrage bleibt im Dokument, wie sie geschrieben wurde; das Ergebnis ist ein erzeugtes Feature mit Verweis auf die Anfrage. Das gilt für alle Features.
- **Wünsche der Welt.** Auch die Welt (das Dokument) kann Wünsche haben: "mindestens 1 Dorf mit Schmiede, 2 Flüsse". Sie ist der oberste Besitzer, wie sonst der Kontinent.
- **Freie Ziele brauchen einen Platzierer.** Wünsche, deren Ziel in keinen Plot passt (Siedlung im Kontinent), und Anfragen werden von einem Platzierer je Typ erfüllt, den die Erweiterung liefert (Ort und Parameter finden). Die Dichte-Generatoren (Hügel, Seen, Dörfer) werden so umgebaut, dass sie auch "genau N, in diesem Bereich" können. Umgesetzt ist bisher nur der Weg über Plots.
- **Drei Zustände von `random`:** `off` (nichts), `wishes` (nur Wünsche der Welt, Anfragen und Wünsche der Features; Dichte-Generatoren und Plot-Typen mit eigenen Zählregeln ruhen), `on` (alles). Damit kann man nur garantieren, was man ausdrücklich verlangt.

### 40.2 Tags, Styles und Zeitalter

- **Es gibt nur Tags, keine Kategorien.** Eine Kategorie sagt auch nur, was etwas ist; dass sie "erlaubt, was dort stehen darf", ist eine Regel auf der Seite des Plots, nicht der Kategorie. Typen, Schematics und Features haben Tags. **Tags sind hierarchisch,** die Ebenen trennt ein Doppelpunkt (`farm`, `farm:grain`, `farm:grain:wheat`): `tag:farm` trifft alle drei, `tag:farm:grain` trifft `farm:grain` und alles darunter, aber weder `farm:cattle` noch das einfache `farm` (umgesetzt, auch für `need`, `attachesTo` und `near_feature`).
- **Das Elternteil gibt vor,** welche Tags ein Kind haben darf (ein Dorf-Plot: `settlement`). Ein Schematic passt, wenn eines seiner Tags unter einem erlaubten Tag liegt. Ein Feature erbt die erlaubten Tags (`inherit`) oder nennt eigene. Ein Schematic trägt Tags (`farm:grain`); beim Zuweisen kopiert der Füller sie an das Feature. Gezählt wird über die Tags des Typs und des Features zusammen, und ein Wunsch nach einem Tag wählt unter Paaren aus Typ und Schematic.
- **Styles** sind registriert und haben Bedingungen (dieselben Bedingungen wie bei Features, in einem Umkreis ausgewertet), ein Gewicht und eine Liste von Zeitaltern. Beispiel: Der Style der Iglus verlangt Kälte im Umkreis. `inherit-style`: ein Feature nimmt den Style des Elternteils, falls dort gesetzt; sonst wird er aus der Umgebung gewählt.
- **Wann und wo der Style entsteht:** am obersten Feature ohne geerbten Style (zum Beispiel das Dorf), einmal nach dem Platzieren, gewürfelt nach Bedingungen und Gewicht. Er steht als erzeugter Wert im Dokument (stabil, von Hand überschreibbar). Alle Kinder erben ihn, damit eine Siedlung einheitlich aussieht. Passt kein Style, gibt es eine Meldung.
- **Zeitalter:** Einstellung der Welt im Dokument, **Standard `Middle Ages`**. Die Namen sind englisch und so, wie sie in der Wirklichkeit heißen; die Erweiterung registriert die geordnete Liste (damit Bereiche wie "von bis" gehen). Vorschlag für die Liste: Stone Age, Bronze Age, Iron Age, Antiquity, Middle Ages, Renaissance, Industrial Age, Modern Age. Ein Style nennt die Zeitalter, in denen er existieren darf.

### 40.3 Schematics

- **Eigenes Datenmodell:** Größe, Palette von Blockzuständen (Blocktyp mit Eigenschaften als Text, zum Beispiel `minecraft:oak_stairs[facing=north]`), Blockdaten als Palettenindex je Zelle, Markierung für "Gelände nicht ändern", optionale Block-Entities, Tags, Zeitalter und Style, erlaubte Drehungen und Spiegelung, Gründung (wie tief nach unten aufgefüllt wird), Gewicht und Bedingungen, **Ports**. Der Kern speichert Blockzustände als Text; der Mod-Teil übersetzt sie.
- **Im Dokument steht nur der Verweis:** Schematic-ID, Drehung, Spiegelung. Die Blockdaten liegen in eigenen Dateien. **Beim Backen werden die verwendeten Schematics samt Prüfsumme in den Plan kopiert** (der Plan bleibt die Identität der Welt, Grundsatz 1; ein Update der Erweiterung ändert eine gebackene Welt nicht).
- **Import:** vanilla Structure-NBT und Sponge-`.schem` (die genauen Formate prüfen wir vor dem Umsetzen im Netz). Ein eigenes Format entsteht aus dem Import.
- **Ein Feature besitzt ein Schematic.** Der Füller wählt es zusammen mit dem Feature: Tags passen, Style (geerbt oder berechnet), Zeitalter, Bedingungen, Gewicht und Größe passt in den Plot (Grundriss nach Drehung im Polygon, Höhe im Höhenbereich).
- **Platzieren beim Chunk-Bau** im Mod, aus den Plandaten, über Chunkgrenzen hinweg. Das Gelände unter dem Grundriss wird eingeebnet wie bei `Leveling` (Abschnitt 39).

### 40.4 Ports

- **Ein Port ist nur eine Schnittstelle:** Position, Richtung, Typ (Straße, Schiene, Wasser ...), Breite, Besitzer. **Ein Plot legt dagegen fest, was dort existieren darf.** Darum bleiben Ports und Plots getrennte Strukturen. Ein Port ist ein Kind-Feature seines Besitzers (so verschwindet er mit ihm). Ein Schematic bringt seine Ports selbst mit (zum Beispiel Haustür, Brückenenden).
- **Verbindungen:** Ein Port hat beliebig viele. **Ein Port wird nur gespeichert, wenn er mindestens 2 Verbindungen hat, der Besitzer eingerechnet** (Haustür: Haus und Straße; Tor: Tor und Straße; Kreuzung ohne Besitzer: mindestens zwei Straßen, echt ab drei). Leere Ports werden nicht gespeichert. Aufgeräumt wird, wenn der Planer seines Bereichs fertig ist; davor darf ein Port weniger haben. Von Hand gesetzte Ports bleiben mit Warnung.
- **Ports an Flächen (Dorf):** Das Dorf legt bei der Erzeugung nur **vorläufige** Kandidaten am Rand an. Der Straßenplaner wählt aus, legt bei Bedarf einen weiteren an, und unbenutzte werden gelöscht, bevor Tor-Schematics gesetzt werden. Ein Dorf hat keine leeren Ports nach außen.
- **Fortsetzungs-Ports (Vorschlag):** Ein Port kann angeben, was an ihm weitergebaut werden darf (ein weiteres Mittelstück oder ein Ende), samt Bedingungen, die am Ende des Stücks ausgewertet werden (noch über Wasser: Mittelstück; über Land: Brückenende). Das trägt Brücken und später Dungeons. Vorbild ist das Jigsaw-System von Minecraft (ein Jigsaw-Block nennt einen Ziel-Pool und einen Ziel-Namen; Quelle: minecraft.wiki, Jigsaw Block). Die Tiefenbegrenzung dort ist noch nicht geprüft; wir brauchen eine, damit es endet.

### 40.5 Straßennetz

- **Der Straßenplaner läuft je Stufe** (Straßen sind Stufe 5), nach der Phase, in der Straßen-Ports entstanden sind, und verbindet im Bereich eines Elternteils alle Straßen-Ports, die noch offen sind. **Geltungsbereich: ein Kontinent.** Eine spätere Phase kann Kontinente verbinden, aber nur, wenn es ein passendes Brücken-Schematic im passenden Style und Zeitalter gibt (im Mittelalter praktisch nie).
- **Verfahren (Vorschlag):** Graph aus den Ports, minimaler Spannbaum plus einzelne Zusatzkanten bei großen Umwegen, Wegsuche über das Gelände mit Kosten für Steigung (`max_grade` des Straßentyps) und Wasser. Eine Straße ist das vorhandene Polylinien-Feature; ihre Enden verweisen auf die Ports.
- **Innerhalb einer Siedlung** (nach dem Netz zwischen den Siedlungen):
  1. Hauptstraße von Tor zu Tor durch die Mitte.
  2. Plots entlang der Straße (neuer Platzierungsmodus: Abstand zur Straße, Eingang zur Straße hin).
  3. Seitenwege zu Plots ohne Anschluss. Ein Weg lohnt sich, wenn er genug benutzbare Plots erschließt, gemessen an Platz und Länge (Nutzen gegen Kosten, bester Weg zuerst, Schwelle). Danach unerreichbare generierte Plots werden entfernt, von Hand gesetzte bleiben mit Warnung.
  4. Weitere Runde, solange Platz ist.

### 40.6 Plots in 3D

- Ein Plot ist heute ein Polygon auf der Fläche. Das Feature hat schon das Feld `vertical` (absolut, relativ zur Oberfläche, relativ zum Grundgestein; Abschnitt 14). **Erste Stufe: Polygon plus Höhenbereich** (ein Prisma, über oder unter dem Gelände). Die Überlappungsprüfung zweier Plots berücksichtigt den Höhenbereich, ein Plot im Untergrund darf unter einem an der Oberfläche liegen.
- **Zweite Stufe (mit dem Untergrund):** beliebige 3D-Formen als Voxelmaske. Dafür fehlen heute die Daten: das Gelände ist 2D, die Carver sind aus (Abschnitt 14). Bis dahin gibt es die Form nur als Datenstruktur.

### 40.7 Meilensteinplan

| Meilenstein | Inhalt |
|---|---|
| 10a | Wunschlisten (Dokument, Textformat, Erfüllung über Plots), `need` mit Alternativen, Füller prüft `need`, hierarchische Tags; Dorf auf Wunschliste umgestellt. **Umgesetzt** (`docs/milestone-10a.md`). |
| 10a-2 | Features ohne Ort, Wünsche der Welt, Platzierer je Typ, `random wishes`. Danach Klippe und die weiteren Detail-Typen als erste Nutzer. |
| 10b | Styles mit Bedingungen, Zeitalter, Style-Wahl und Speicherung (noch ohne Blockdaten). |
| 10c | Schematic-Format, Registry, Import, Kopie beim Backen, Wahl im Füller, Platzieren beim Chunk-Bau. |
| 10d | Ports, Straßenplaner zwischen Siedlungen, Straßen und Tore im Dorf. |
| 10e | Plots in 3D (Prisma), Untergrund-Plots. |
| 10f | Fortsetzungs-Ports (Brücken mit Mittelstücken, Dungeons), Verbindung von Kontinenten. |

### 40.8 Offene Punkte

- Textformat der Ports und Schematic-Verweise (Vorschlag folgt vor der Umsetzung, wie bei den Plots). Das der Wünsche steht in 40.1.
- Liste der Zeitalter und wie ein Style einen Bereich angibt.
- Wahl zwischen mehreren passenden Schematics, wenn der Plot knapp ist (Größe gegen Gewicht).
- Jigsaw-Vorbild genauer ansehen (Tiefe, Verbindungsarten), bevor 10f entworfen wird.
- Grenzfälle der Straßenplanung (Flüsse, Hänge, Wälder als Kosten).

### 40.9 Beispiel Klippe (Festlegung vom 21.12.2026)

Die Klippe ist nicht fest im Kontinent verdrahtet. Der Kontinent (und das Gebirge) **bietet Küsten-Plots an**: der Plot-Typ hat Abfragen, die dort gelten, wo Land ans Meer grenzt (bei Bedarf zusätzlich: wo das Land hoch liegt). Der Plot-Generator schneidet entlang dieser Küstenstücke Plots. **Bewerber** nennen über `fitsPlot` den Küsten-Plot: die Klippe mit eigenen Bedingungen (Höhe über dem Meer, Hang) und einem Gewicht, sie verbraucht den Plot; die weiche Küste ist der Normalfall, wenn keine Klippe gewählt wird. Der Füller zieht unter den Bewerbern, deren Bedingungen am Plot gelten, nach Gewicht. Allgemein: **Die Regel, wo ein Plot entstehen darf, steht beim anbietenden Feature, die Regel, was hineinkommt, bei den Bewerbern.** Vorbehalt: die grobe Basishöhe entsteht vor den Plots, die Klippe wirkt erst in den feinen Feldern; am Gebirgsrand muss die grobe Höhe schon steil genug sein (`coast_fade`, Abschnitt 39).

## 41. Terraforming-Runde: flaches Land, Plots, Features formen das Gelände (Entwurf, noch nicht umgesetzt)

Stand der Abstimmung vom 21.12.2026. Anlass: Die Reihenfolge "erst glattes Küstenprofil und Landform-Aufschüttung, dann Plots" geht nicht auf: Eine Klippe entsteht in einem Gelände, das vorher glatt gerechnet wurde, ein Strand braucht von Anfang an einen langen Abfall, und Hügel wirken nachträglich aufgeschüttet. **Nichts davon ist umgesetzt.** Es ersetzt die Zirkel-Entscheidung aus Abschnitt 39 und Teile von Meilenstein 8a (Küstenprofil in `BaseFieldsStage`) und 9b (Offsets in `LandformStage`).

### 41.1 Idee

1. **Kontinente sind zuerst nur flache Landmasken.** Sie haben ein Polygon und den Küstenabstand (`coast_distance`), aber kein Küstenprofil und kein Relief.
2. **Der ganze Kontinent wird mit Plots gefüllt, lückenlos.** Jeder Plot bekommt ein Feature mit dem Tag **`terraform`**: Gebirge, Plateau, Vulkan, Hügel, Ebene und die Küstenformen (Strand, Klippe, Bucht). Alles, was die Landschaft groß verändert, entsteht in dieser Runde, auch Hügel.
3. **Das Gelände entsteht aus diesen Features.** Jedes Feature wächst von seinem Startpunkt (Wachstumsrate, Wachstumsradius und Höhenprofil des Typs), bis es den Rand seines Plots erreicht. Die Höhen der Features addieren sich mit Gewicht und klingen zum Plot-Rand auf null aus, damit an Plot-Grenzen keine Stufen entstehen.
4. **Danach** (neue Berechnung des Plans) kommen Seen und Flüsse, aus dem Gelände abgeleitet (41.7), dann Dörfer, Straßen und der Rest.

### 41.2 Ablauf der Phasen

| Phase | Inhalt |
|---|---|
| 0 | Kontinente (Maske, Küstenabstand), flach |
| 1 | Terraforming-Runde: Samen, gemeinsames Wachstum der Plots, Standard-Füller; die Features schreiben in das grobe Höhenfeld |
| (Neuberechnung) | Höhe = flache Grundhöhe plus die Summe der Beiträge der `terraform`-Features |
| 2 | Hydrologie: Senken füllen, Seen, Flüsse |
| 3 und höher | Siedlungen, Straßennetz, Häuser (Abschnitt 40) |

### 41.3 Samen und gemeinsames Wachstum

- **Erst alle Samen, dann gemeinsam wachsen.** Wachsen die Features nacheinander, bekommt das erste das meiste Land und das Ergebnis hängt von der Reihenfolge ab. Darum werden zuerst alle Startpunkte gesetzt und dann alle Plots gleichzeitig vergrößert.
- **Samen:** Wie viele von welchem Typ, kommt aus den Wünschen des Kontinents (Abschnitt 40.1: "4 Gebirge, 10 Hügel"). Für jeden Punkt wird der Bewerber nach Bedingungen und Gewicht gewählt. **Die Bedingungen dürfen nur Größen kennen, die es vor dem Gelände gibt:** Küstenabstand, Lage, seedbasierte Felder wie Klima. "Gebirge weit von der Küste" geht, "Gebirge auf hohem Land" nicht.
- **Samenform:** Ein Samen ist ein Punkt oder ein Pfad (Gebirgsachse, 41.11).
- **Wachstum:** Jedes Feature bringt Wachstumsrate und Größengrenzen mit. Ein Plot hört auf, wenn er seine Maximalgröße erreicht oder an einen Nachbarn stößt. Die Rate bestimmt, wie viel Land ein Feature im Verhältnis bekommt. Damit bekommt die Wachstumsgeschwindigkeit der Blobs (Abschnitt 39, `speed`) erst eine Wirkung.
- **Rest:** Was danach noch frei ist, bekommt ein Standard-Feature ohne Bedingungen (die Ebene). Es gibt keine Lücken.
- **Reihenfolge-unabhängig und deterministisch:** gleichzeitige Schritte auf einem Raster, Zufall aus Seed und Feature-ID.
- **Vorbild im Code:** Kontinente (8b) und die Aufteilung in Landformen (9b) entstehen schon durch Wachstum im Wettbewerb auf einem groben Raster (laut `docs/milestone-8b.md` und `docs/milestone-9b.md`). Das Verfahren wird verallgemeinert: Samen von beliebigen Bewerbern, eigene Rate und Größe je Feature.

### 41.4 Zwei Muster für Plots

- **Gemeinsamer Plot-Typ** (Abschnitt 39, umgesetzt): Der Plot-Typ legt Ort, Form und Größe fest, mehrere Bewerber passen hinein (Dorf: Marktplatz, Schmiede). Das bleibt.
- **Feature-eigener Plot** (neu): Der Feature-Typ deklariert seine Plot-Regeln selbst: Größe, Form, Wachstum, Bedingungen für den Samen. Der Plot entsteht mit dem Feature. Grund: Ein Hügel braucht einen kleinen, ein Gebirge einen riesigen Plot. Steht die Größe des Plots vor der Wahl des Bewerbers fest, passt sie für beide nicht.
- **Wer bestimmt, wo Plots entstehen?** Im ersten Muster der Plot-Typ (`attachesTo`, Abfragen, Regeln), das Eltern-Feature liefert nur den Bereich und seine Wünsche. Im zweiten das Feature selbst. In beiden Fällen sagen die Bewerber nicht, wo ein Plot liegt, sondern nur, ob sie hineinpassen.

### 41.5 Küste

- **Die ganze Küste braucht einen Plot.** Flaches Land endet sonst in einer senkrechten Stufe zum Meeresboden. Der Küsten-Plot-Typ deckt 100 % der Küste ab, mit einem Standard-Bewerber (weicher Strand) ohne Bedingungen und niedrigem Gewicht. Klippe, Bucht und Hafen sind Bewerber mit eigenen Bedingungen und Gewichten (Abschnitt 40.9).
- **Der Plot reicht ins Meer.** Der Abfall zum Meeresboden gehört zur Küstenform; der Bereich eines Plots ist darum nicht auf das Polygon des Kontinents beschränkt, sondern darf einen Streifen ins Wasser umfassen (heute bis etwa 700 Blöcke).
- **Der freie Meeresboden** (außerhalb der Küsten-Plots) ist eine flache Grundtiefe.

### 41.6 Terraform-Features

- **Tag `terraform`** (Unterstufen möglich, zum Beispiel `terraform:mountain`). Eigenschaften: Wachstumsrate, Wachstumsradius, Höhenprofil (Höhe, Form, Rauschen für Grate), Verhalten am Plot-Rand (klingt auf null aus).
- **Beiträge addieren sich** mit Gewicht (wie heute der Betrag der Landformen mal seine Maske). Das vermeidet Stufen zwischen angrenzenden Plots. Wer sich nicht addieren darf, setzt es ausdrücklich.
- **Auflösung:** Große Features schreiben in das **grobe** Feld (32 Blöcke je Zelle bei den Landformen, 8 beim Höhenfeld). Eine Zelle je Block wäre bei tausenden Blöcken Ausdehnung zu groß (die Warnung steht schon in `LandformStage`; ungemessen für Küstenstreifen). Nur die Klippenkante braucht feine Felder in einem schmalen Streifen.
- **Von Hand gesetzte Terraform-Features** haben einen von Hand gezeichneten Plot oder einen Startpunkt, aus dem der Plot wächst. Dafür muss das Neuwachsen von Hand gesetzter Blobs aus der Definition gebaut werden (offen seit 9c).

### 41.7 Seen und Flüsse aus dem Gelände

- **Seen:** Wo ein Tal keinen Abfluss hat, wird es gefüllt (Senken füllen, zum Beispiel nach dem Priority-Flood-Verfahren auf dem groben Raster). Der Füllstand bestimmt Wasserfläche und Tiefe. Das ersetzt die heute zufällig gestreuten Seen.
- **Flüsse:** entlang der Abflussrichtung und der Menge des zufließenden Wassers, von Quellen bis ins Meer.
- Das ist ein eigener Schritt nach der Terraforming-Runde (Phase 2).

### 41.8 Was sich ändert

- `BaseFieldsStage`: das feste Küstenprofil entfällt, die Basis ist flach. Die Rausch-Welligkeit entfällt oder wird ein Terraform-Feature.
- `LandformStage` und `LandformGenerator`: gehen in der Terraforming-Runde auf (Gebirge, Plateau, Ebene, Wasserfläche als Features mit eigenem Plot).
- Hügel- und Seen-Generator (Dichte, zufällig gestreut): Hügel werden Terraform-Features, Seen werden abgeleitet.
- `coast_fade` (Abschnitt 39) entfällt.
- Alle Referenzwerte ändern sich. Die Dokumente zu 8a und 9b beschreiben dann einen überholten Stand.

### 41.9 Offene Punkte und Risiken

- **Addition und Plot-Grenzen:** Reicht "klingt auf null aus" für Features, die mit Absicht aneinander anschließen (Plateau neben Gebirge mit gemeinsamem Hang)?
- **Wie viel Rauschen** im Feature und wie viel in der Grundhöhe.
- **Feine Küstenkante:** Auflösung und Speicher der Klippe, noch zu messen.
- **Meeresboden:** Form des Schelfs und der Tiefsee (flach oder mit eigenen Features).
- **Hydrologie** auf dem groben Raster: Genauigkeit gegenüber feinen Tälern.
- **Wünsche des Kontinents** (Abschnitt 40.1) liefern die Anzahl der Samen; das Platzieren freier Ziele (10a, zweiter Teil) ist deshalb Voraussetzung.

### 41.10 Meilensteinplan

| Meilenstein | Inhalt |
|---|---|
| 10a-2 | Features ohne Ort, Wünsche der Welt, Platzierer je Typ, `random wishes` (Abschnitt 40.1) |
| 11a | Verallgemeinertes Wachstum (Samen von Bewerbern, Rate und Größe je Feature), Tag `terraform`, flache Basis, Standard-Füller; Neuwachsen von Hand gesetzter Blobs; Pfad als Samen mit Spitzen und Wachstum nach Richtung (41.11, Stufe 1) |
| 11b | Küsten-Plots mit Streifen ins Meer, Strand, Klippe, Bucht |
| 11c | Gebirge, Plateau, Vulkan, Hügel als Terraform-Features, Abbau von `LandformStage` |
| 11d | Hydrologie: Senken, Seen, Flüsse aus dem Gelände |
| 11e | Ketten über Ports (41.11, Stufe 2), nach den Ports aus 10d |

### 41.11 Ketten, Spitzen und Wachstum nach Richtung (Festlegung vom 23.12.2026)

Ein Gebirge ist meistens eine Kette. Das wird in zwei Stufen gebaut.

**Stufe 1: ein Feature mit Pfad als Samen (mit 11a)**
- **Pfad statt Punkt:** Der Samen ist die Achse des Gebirges. Der Generator würfelt sie aus den Parametern des Typs (Länge, Richtung, Windung). Der Plot wächst um die Achse herum, im Wettbewerb mit den anderen Plots (41.3).
- **Höhe:** aus dem Abstand zur Achse (Querschnitt) und einer Hüllkurve entlang der Achse (Gipfel in der Mitte, Abfall an den Enden), dazu Rauschen für einzelne Gipfel.
- **Spitzen:** Dem Pfad können Punkte gegeben werden, an denen das Wachstum schneller ist, damit einzelne Spitzen entstehen. Zwischen den Punkten wird weich interpoliert (eine Kurve entlang des Pfades).
- **Wachstum nach Richtung:** Das Feature deklariert mehrere Richtungen mit je einer Geschwindigkeit; dazwischen wird weich interpoliert. Eine Richtung besteht aus Himmelsrichtung (Azimut) und Anstiegswinkel. Der Anstiegswinkel ist die **Steilheit der Flanke** in diese Richtung, die Geschwindigkeit ist die Reichweite. So kann ein Berg nach einer Seite steil und nach der anderen flach abfallen, oder eine Stelle mehr nach oben als zur Seite wachsen. Gewählt wird keine Wachstumssimulation in 3D (zu teuer, schwer vorhersagbar): der **Fußabdruck** wächst im Wettbewerb auf dem Raster mit richtungsabhängiger Geschwindigkeit, die **Höhe** folgt aus einer Formel mit denselben Richtungswerten.
- **Umfang am Anfang:** Pfad, Punkte am Pfad und bis zu 8 Richtungen. Die volle Kugel mit beliebigen Vektoren kann später folgen. Dieselbe Funktion ist später für Vulkane, Höhlen und Dungeons brauchbar.
- **Raster-Artefakte:** Richtungsabhängiges Wachstum auf einem Raster erzeugt leicht Kanten entlang der Achsen. Das braucht Genauigkeit am Plot-Rand und Tests.
- **Daten:** Die Listen "Richtung, Steilheit, Geschwindigkeit" und "Punkte am Pfad" sind strukturierte Parameter. Das Textformat dafür wird vor der Umsetzung vorgeschlagen.

**Stufe 2: Verkettung über Ports (mit 11e, nach 10d)**
- Ein Port (Abschnitt 40.4) hat Position, Richtung, Typ (zum Beispiel `ridge`) und Schnittstellenwerte (Höhe, Breite, Steigung). Das Feature deklariert, welche Ports es anbietet und mit welchen es sich verbinden darf. Zwei Features werden verbunden, indem ihre Ports zusammengelegt werden.
- **Übergang:** Passen die Schnittstellenwerte, werden die Beiträge über eine Übergangslänge geblendet. Passen sie nicht, kommt ein **Übergangs-Feature** dazwischen (bei Bergen ein Sattel oder Pass, bei Straßen eine Brücke), das eines der beiden Features oder der Port-Typ nennt.
- Das ist derselbe Mechanismus wie bei Straße und Brücke. Auch Flussabschnitte, Gebirgsketten aus verschiedenen Abschnitten und Dungeons nutzen ihn.
- **Offen:** welche Werte ein Port tragen muss, wie die Übergangsregeln deklariert werden.
