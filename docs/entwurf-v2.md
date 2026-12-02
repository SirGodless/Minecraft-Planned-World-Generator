# Entwurf v2: Feature-Plan, Bedingungen, Erweiterungs-API

Stand: 02.12.2026. Entwurf, noch kein Code. Er ersetzt den Aufbau von v1 (Branch `v1`, Stand 17ff3eb) und weicht an mehreren Stellen von `docs/spec/` ab (siehe Abschnitt 17).
Alles hier stammt aus dem Gespräch mit dem Repo-Besitzer. Was ich ergänzt oder angenommen habe, steht unter "Annahmen und offene Fragen" (Abschnitt 16).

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

Damit zufällig erzeugte Dörfer ihre Kinder unterbringen, stellt der Elternteil-Typ **Plätze** bereit (`plot:large`, `plot:near_market`), und das Kind deklariert, welchen Platz es braucht. Der Elternteil muss seine Kinder (nach ID sortiert) zuerst als feste Eingaben behandeln, ihre Flächen reservieren und erst danach den Rest zufällig füllen.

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
- Kacheln werden bei Bedarf geladen (Index, Zwischenspeicher mit Verdrängung), nur die Kacheln nahe der Spieler liegen im Speicher. - **Grobe und feine Daten:** Es gibt überall eine grobe Schicht (etwa 8 Blöcke je Zelle). Feine Kacheln (feiner, bis 1 Block je Zelle) gibt es nur dort, wo Features wirken, also im Einflussbereich (`bounds`) plus Rand. Sie werden als **Abweichung** zur hochgerechneten groben Schicht gespeichert (fein minus grob). Am Ende des Einflussbereichs fällt sie auf null, deshalb gibt es keinen Sprung zwischen feinen und groben Bereichen. Außerhalb liefert das Chunk-Erzeugen das Feindetail aus Rauschen.
- **Die Auflösung ist je Schicht einstellbar.** Ob so viel Detail sinnvoll ist, wird gemessen (Meilenstein 2 und 3), bevor wir es festschreiben.
- **Schätzung vor dem Backen:** Aus Weltgröße, Auflösungen und Fläche der Feature-Bereiche (also ohne Backen) wird eine Größe auf Platte, Arbeitsspeicher und Dauer geschätzt (als Spanne). Der Benutzer muss sie bestätigen. Reichen die verfügbaren Ressourcen nicht, wird das Backen abgelehnt, mit dem Grund.
- Das Feindetail entsteht beim Chunk-Erzeugen aus dem gespeicherten Plan, dem Seed und dem Zufallsstrom der Features.
- Der Gesamtplan wird gegen die Dokument-Prüfsumme (Dokument, Erweiterungen und ihre Versionen) validiert. Passt sie nicht, gibt es einen Fehler.
- Das Backen läuft asynchron und lässt sich abbrechen.

## 13. Chunk-Erzeugung

Ein eigener `ChunkGenerator` (wie in v1) liest den gespeicherten Plan und die Feature-Bauer. Die Biom-Quelle bildet Ökosysteme auf Biom-Einträge ab (datengetrieben, beliebig viele eigene Biome per Datendatei). Die Biomabfrage ist 3D, wir nutzen anfangs nur die Oberfläche.

**Zu testen, bevor wir darauf bauen:** ob Vanilla-Clients eigene Biome aus dem Server-Datenpaket annehmen (Registry-Synchronisierung). Das ist der erste Test von Meilenstein 0.

## 14. Untergrund (Vorbereitung, noch nicht implementiert)

- Features haben das optionale Feld `vertical`: absolut, relativ zur Oberfläche oder relativ zum Grundgestein. Standard ist die Oberfläche.
- Felder und Kacheln haben eine vertikale Adresse, die zunächst immer "Oberfläche" ist. Für den Untergrund kommen später grobe 3D-Felder (gestapelte Schichten, etwa 32×32 Blöcke horizontal, einige Schichten vertikal; Annahme).
- Untergrund und Oberfläche sind getrennte Stufen. Die Oberfläche wird zuerst geplant. Untergrund-Features dürfen sie lesen. Die Oberfläche hängt nur vom Untergrund ab, wenn ein Feature das ausdrücklich deklariert (vermeidet Zyklen).
- Biome sind in Minecraft bereits 3D abfragbar.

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

Annahme:
6. Die Zahlen zu Speicher (Abschnitt 12) und Untergrundauflösung (Abschnitt 14) sind Schätzungen. Große Datensätze sind kein Problem, wenn sie in Kacheln liegen, indexiert sind und nur bei Bedarf geladen werden. Engpässe sind eher Rechenzeit und Arbeitsspeicher beim Backen, Plattenplatz bei Sicherungen und Server-Hosting sowie Algorithmen mit globalem Bedarf (Wasserfluss).

Offen:
- Dokumentformat im Detail (JSON, Binärformat oder beides) und Versionierung der Erweiterungen.
- Ob Erweiterungen reines Java sind oder auch datengetrieben (JSON) Features und Bedingungen definieren dürfen. Mein Vorschlag: zuerst Java, danach eine JSON-Schicht auf derselben Registry.
- Wie genau Plätze (Abschnitt 8) für verschiedene Elternteil-Typen aussehen. Das hängt vom ersten Elternteil-Typ ab (Dorf) und wird dort festgelegt.
- Umgang mit gleichzeitigem Bearbeiten durch mehrere Spieler im Hub.
- Bäume und Erze als Werte (Abschnitt 10).
- Bau und Stile der Dörfer (Mauer, Beruf, Stil).

## 17. Abweichungen von der Spec

- Vanilla-Generierung wird nicht mehr genutzt (ersetzt Prinzip 3 aus v1 weiter).
- Der Seed ist nicht mehr die Weltidentität, sondern der Plan.
- Zusatz zur Spec: Features, Bedingungen, Abhängigkeiten, Erweiterungs-API, Untergrund-Vorbereitung.
- Feature-Platzierung (Bäume, Erze) wird nicht durch Vanilla-Dekoration erledigt, sondern über die API.
- Die Spec-Stufen A und B (Grobplan, Gelände-Backen) bleiben als Idee erhalten (Planen, Backen), aber als Stufen im neuen Kern.

## 18. Meilensteine

| Nr. | Inhalt | Ergebnis |
| --- | --- | --- |
| 0 | Test: eigene Biome und eigener Chunk-Generator mit Vanilla-Client, Registry-Synchronisierung, Spawn | Ja/Nein für Abschnitt 13, Spike-Bericht |
| 1 | Kern: Dokument laden und speichern, Feature-Modell, Registrierung, Raumindex, Felder, Stufen | Dokument rein, Felder raus, Tests |
| 2 | Backen und Speichern (Kachelpyramide), Prüfsumme, Chunk-Generator liest den Plan | Spielbare einfache Landschaft ohne Features |
| 3 | Features: Gewässer und Straßen als erste Features, Beiträge zu Feldern | Gelände um Gewässer und Straßen |
| 4 | Bedingungen, Abhängigkeiten, Teile und Plätze (erster Elternteil: einfaches Dorf) | Schmied-Beispiel läuft |
| 5 | Zufallsmodus (Generator) als Erweiterung | Seed erzeugt ein Dokument |
| 6 | Editor außerhalb von Minecraft, 2D mit Zoom | Features setzen und einstellen |
| später | Untergrund, Bäume, Erze, Dörfer mit Stilen, Hub im Spiel | |

## 19. Umgang mit dem v1-Code

- Der bisherige Stand liegt unverändert im Branch `v1`.
- Wiederverwendbar als Algorithmen für den Zufallsmodus und für Stufen: Rauschen (`Noise`), Prioritäts-Flut und Flussbildung, Flussformung, Pfadsuche für Straßen, deterministische Tests und Prüfsummen.
- Nicht übernommen: die feste Pipeline, `Plan` als Raster-Ergebnis ohne Dokument, die Verknüpfung mit Seed als Identität, die Mod-Seite mit `PlanHolder` pro Seed.
