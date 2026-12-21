# Entscheidungen und Abweichungen von der Spec

> **Neuer Entwurf (02.12.2026):** `docs/entwurf-v2.md` ersetzt den Aufbau von v1 (Branch `v1`). Dieses Dokument beschreibt den Stand von v1 und ist größtenteils **historisch** (Spikes, Mixins, Stufen A und B). Gültig und weiter gepflegt ist nur der Abschnitt "Entscheidung: Plots als Features" am Ende.

Stand: 30.11.2026. Hier steht, wo die Umsetzung von `docs/spec/` abweicht oder die Spec etwas offen lässt.

## Entscheidung: eigener Chunk-Generator (ersetzt Spec-Prinzip 3)

Die Spec verlangte "kein eigener ChunkGenerator, stattdessen Vanilla-Noise-Generator mit eigenen DensityFunction-Typen". Das gilt nicht mehr, auf Wunsch des Repo-Besitzers:
Die Weltgenerierung wird so weit wie möglich von Vanilla getrennt, und was Vanilla Probleme macht, wird selbst geschrieben.

- **Grund:** Der Vanilla-Noise-Generator verlangte für Wasser, Carver und Struktursets Mixins (Spikes 3 und 4). Der eigene Generator (`PlannedChunkGenerator`, in 26.3 nur wenige abstrakte Methoden)
  erledigt das ohne Mixin und liest die Planhöhe direkt, ohne Dichtefunktion. Gleiche Messergebnisse, bei 4.064 Blöcken Höhe etwa 3-mal schneller (Spike 7).
- **Was bleibt Vanilla:** Biome (nur Vanilla-Biome, Version 1), Features (Bäume, Erze), Strukturen (Dörfer per ID), Licht, Chunk-Speicherung, Mob-Spawns.
- **Mod bleibt auf 26.3.** Ein Wechsel auf neuere Versionen wäre später eine Umschreibung.
- **Mixins:** keine mehr. Der Dorf-Mixin (Drehung) ist weg, Dörfer drehen sich wie in Vanilla zufällig. Eine Ausrichtung nach der Straße kommt mit einem eigenen Strukturtyp.
- **Verlust:** Kombinierbarkeit mit anderen Gelände-Mods war ohnehin ausgeschlossen (Spec).
- **Stand der alten Spikes:** Branch `spikes-phase0`.

## Phase 1: Startwerte und Entscheidungen

- **Startwerte** für die offene Entscheidung der Spec (Breite von Flüssen und Straßen, Brückentypen, Dorfabstand, Gebirgshöhe) stehen in `docs/archive/phase-1-planer.md` und in `PlanConfig.defaults`.
- **Siedlungen:** Standardabstand 2.500 Blöcke (auf Wunsch des Repo-Besitzers, sehr dünn besiedelt), über `settlementSpacingBlocks` und `--spacing` einstellbar. 640 Blöcke gäbe etwa ein Viertel der Siedlungen von 400. Die Planer-Tests nutzen einen festen Abstand von 640, damit sie unabhängig vom Standardwert viele Siedlungen, Straßen und Querungen prüfen. Planformat 8 (danach 9, siehe unten).
- **Wassermenge einstellbar (Planformat 9):** `lakeAmount` (Standard 0,4, 0 = keine Seen) und `riverDensity` (Standard 1,0, 0 = keine Flüsse). Der Standard hat weniger als halb so viele Seen, weil Seen den größten Teil des Binnenwassers ausmachten.
- **Straßen und Wasser (Planformat 9):** feste Kosten je Querung (200) plus Mindestabstand zwischen Querungen (200 Blöcke) mit Neuplanung (höchstens drei Durchläufe). Straßen queren weniger und seltener direkt hintereinander, der Zusammenhang der Siedlungen bleibt (Test).
- **Querungen:** werden aus der fertigen Straßenlinie abgeleitet, nicht aus dem Rasterpfad. Klima: Breitengrad großräumig verwirbelt, damit Klimagrenzen nicht schnurgerade verlaufen.
- **Landmassen:** Kontinente und Inseln aus zwei Zufallsrastern (statt einem Rauschfeld), je Seed eigene Kennwerte. Der erste Entwurf erzeugte pro Welt immer dieselbe eine Insel. Planformat 4.
- **Straßen:** Kostenvariation und sanfter Bogen für fast gerade Straßen, damit keine Straße schnurgerade zwischen zwei Dörfern verläuft.
- **Küstenform:** abgerundeter Weltrand (Superellipse) mit verwirbelter Küste statt Abstand zum quadratischen Rand. Der erste Entwurf lieferte rechteckige Kontinente. Planformat deshalb 2.
- **Flüsse:** geformte Linien (Glätten, Mäander nach Gefälle, weiche Breite, Zuflüsse rasten ein) sind die einzige Quelle für Flussraster, Wassernähe und Querungen. Planformat 3.
- **Rauschen:** Gradienten-Rauschen statt Value-Noise. Value-Noise erzeugte rechtwinklige Gebirgs- und Seeformen (Gitter-Artefakte).
- **Brücken:** Zusatzkosten der Pfadsuche je Block Flussbreite, Querungsknoten mit Typ nach Spannweite (Spec, Abschnitt Brücken).
- **Determinismus:** nur eigene Hash- und Rauschfunktionen und `StrictMath`. Referenzprüfsumme im Test, Änderung nur mit Erhöhung von `PlannerInfo.PLAN_FORMAT_VERSION`.

## Versionen (überholen die Spec)

| Was | Spec | Umsetzung | Quelle |
| --- | --- | --- | --- |
| Minecraft | 26.x, aktuell 26.3 | 26.3 | Mojang-Versionsmanifest (latest release) |
| Loom | 1.15 | `1.19-SNAPSHOT` | offizielle `fabric-example-mod`, Branch 26.3. Maven-Metadaten nennen 1.19.6 als Release |
| Gradle | 9.4.0 | 9.8.2 | `fabric-example-mod`, Branch 26.3 |
| Fabric Loader | offen | 0.20.1 | Fabric Meta (stabil) |
| Fabric API | offen | 0.167.0+26.3 | Fabric Maven |
| Java | 25 | 25 (Oracle JDK 25.0.5) | |

Hinweis: Gradle 9.8.2 wurde über TLS von `services.gradle.org` geladen. Die Prüfsummen-Datei liegt auf `downloads.gradle.org`,
das in der Entwicklungsumgebung gesperrt war. Die Distribution ist deshalb nicht gegen die offizielle Prüfsumme geprüft.

## Projektstruktur

- `planner-core` (v1-Planer, entfernt, siehe `docs/archive/README.md`), jetzt `api`, `core`, `base`: reines Java, keine Minecraft-Abhängigkeit (Spec, Prinzip 7).
- `mod`: Fabric-Mod mit getrennten Quellsets `main` (Server) und `client`, damit kein Client-Code in Plan und Generator gerät.
- Package-Basis `io.github.sirgodless.plannedworld`, Mod-ID `plannedworld`.

## Ergebnisse aus Spikes, die die Spec ändern

- **Zellgrößen (Spike 6):** `size_horizontal` und `size_vertical` gibt es in 26.3 nicht mehr. Die Zellgröße steht an der `interpolated`-Funktion
  (Hauptgelände 4 × 4 × 8 Blöcke). Siehe `docs/archive/spikes/spike-06-zellgroessen.md`.
- **DensityFunction-API (Spike 1):** komplett neu (kompilierte Sampler). Siehe `docs/archive/spikes/spike-01-densityfunction-api.md`.

- **Wasser (Spike 3):** Vanillas Fluid-Picker ist fest verdrahtet. Wasser pro Spalte geht nur über einen Mixin, der im Vanilla-`NoiseBasedChunkGenerator`
  den Picker ersetzt. Ein eigener ChunkGenerator bleibt unnötig (Prinzip 3 gilt), aber "Logik in Java" heißt hier: ein kleiner Mixin auf einen Vanilla-Typ.
  Siehe `docs/archive/spikes/spike-03-wasser.md`.
- **Strukturen (Spike 4):** Eigener Placement-Typ plus zwei kleine Mixins (Vanilla-Dörfer abschalten, Drehung vom Plan). Siehe `docs/archive/spikes/spike-04-strukturplatzierung.md`.
- **Biome (Spike 2):** Eigene `BiomeSource` im Vanilla-Noise-Generator, kein Mixin nötig. Sie ist der saubere Ort, um "Planwelt" zu erkennen. Siehe `docs/archive/spikes/spike-02-biome.md`.
- **Multiplayer (Spike 8):** Auf Protokollebene können Clients ohne Fabric beitreten, solange nichts in einer von Fabric synchronisierten Registry (block, item, entity_type, fluid, mob_effect, potion, sound_event, particle_type) landet. Siehe `docs/archive/spikes/spike-08-vanilla-clients.md`. Neu in 26.3: `white-list=true` als Standard.
- **Höhe (Spike 7):** Chunk-Zeit wächst etwa proportional zur Höhe (4.064 statt 384 Blöcke: grob 6- bis 12-fach). Höhe bleibt konfigurierbar, Standard Vanilla. Siehe `docs/archive/spikes/spike-07-hoehe.md`.
- **Backen (Spike 5):** Stellvertreter-Last bei 8192² braucht rund 1 GB Heap und etwa 5 s, bei 16384² rund 3,4 GB und 23 s (13 Byte Arbeitsspeicher pro Zelle). Siehe `docs/archive/spikes/spike-05-backen.md`.
- **Höhlen vorerst aus:** Vanillas Carver (Höhlen, Schluchten) sind in Planwelten abgeschaltet (Mixin auf `generateCarvers`), die Noise-Höhlen fehlen in unserer Dichtefunktion ohnehin. Eigene Höhlen kommen in Phase 7.
- **Biom-Quelle (26.3):** `BiomeSource` arbeitet jetzt mit `createResolver(Climate.Sampler)` und `BiomeResolver`, nicht mehr mit `getNoiseBiome(x, y, z, sampler)`.
- **Chunk-Stufen (26.3):** `NOISE` gibt es nicht mehr. Dichte, Oberfläche und Carver laufen in `TERRAIN`.

## Annahmen, die ich beim Umsetzen treffe (bitte prüfen)

1. **Hydrologie und Biome (Zirkel):** In Stufe A kommen Flüsse (Schritt 2) vor Klima und Biomen (Schritt 3), die Spec verlangt aber, dass kein Fluss durch
   eine vollständig trockene Wüste läuft. Auflösung: Die Feuchte im Klimamodell wird aus dem Abstand zu Wasser berechnet. Trockene Biome entstehen so von selbst abseits der Flüsse.
2. **Geländeformung:** Stufe B backt die Zielhöhe (inklusive Täler, Straßenkorridore, Plateaus) ins Höhenraster.
   Beim Chunk-Erzeugen kommt nur Feindetail aus Rauschen plus Abstand zu den Vektoren dazu.
3. **Detailstufe bei kleinen Welten:** Die Tabelle der Spec klammert auf mindestens 1 Block pro Zelle. Damit hat "Detailliert" bei 4.096 Blöcken
   nur 4.096 × 4.096 Zellen und nicht 8.192 × 8.192. Ich halte die Klammerung auf 1 Block pro Zelle fest.
4. **Lizenz:** `LICENSE` enthält den unveränderten PolyForm-Noncommercial-1.0.0-Text und darunter drei Zusatzerlaubnisse (Serverbetrieb, API-Nutzung, Forks).
   Die Zusatzerlaubnisse habe ich ohne juristische Prüfung formuliert. Copyright-Zeile nennt "SirGodless".

## Entscheidung: Plots als Features (10.12.2026)

Auf Wunsch des Repo-Besitzers werden Plots ein allgemeiner Mechanismus (Entwurf in `docs/entwurf-v2.md`, Abschnitt 39). Kurz: Plots sind Features mit Polygon-Geometrie im Plan-Dokument; jedes Feature kann beliebig viele anbieten; Plot-Typen werden getrennt deklariert und entstehen durch Bedingungen auf dem Elternfeature; Kandidaten füllen sie nach Bedingungen und Gewicht, ein Plot nimmt genau ein Feature auf, ein Verbrauchs-Flag am Typ steuert das. Modifier sind frei von der Hierarchie. Gründe: Die Entscheidung "weiche Küste oder Klippe" (und ähnliche Fälle) soll nicht in einem Typ verdrahtet sein. Eine Datenstruktur (Polygon) hält die Weiterverarbeitung einfach. Ersetzt für neue Plots den Provider-Code aus Abschnitt 8; der Siedlungsplaner kommt danach.

**Festlegungen vom 10.12.2026 zu den offenen Punkten:** (1) Keine neue Art von Bedingung. Plot-Typen nennen Abfragen (`where`) mit denselben Bedingungen wie Feature-Typen; der Kern wertet sie auf einem Raster aus, wo alle zutreffen, ist Platz. (2) Keine feste Obergrenze: ein Plot-Typ kann `count min/max`, `cover min/max` (Flächenanteil) und `gap` angeben. (3) Textformat: Plots sind `feature`-Einträge mit Plot-Typ, `in=` und Form-Zeile (`circle`, `rect`, `path`, `blob`) in Weltkoordinaten; Blob mit Ursprung, `speed`, `seed`, `size`. Einzelheiten in `docs/entwurf-v2.md`, Abschnitt 39.

## Entscheidung: Dorf auf Plots umgestellt, kein automatischer Platz mehr (10.12.2026)

Beim Umbau von Dorf, Markt und Schmiede (Meilenstein 9c) hat der Repo-Besitzer entschieden: Plots stehen im Plan, es gibt keine automatische Platzvergabe und keine automatische Anlage von Features mehr. Von Hand gesetzte Kinder brauchen von Hand gesetzte Plots; im Zufallsmodus erzeugen der Plot-Generator und der Füller Plots und Inhalt. `createIfMissing` der Abhängigkeiten ist entfernt, die Schmiede verlangt nur noch einen Markt im selben Ort. Folgen: `resolved.bin` hat Version 2 (ohne Plot und `created`), die Referenzwerte für Dorf und Zufallsdokument sind neu, das Plot-Polygon hat als Anker den Ursprung seiner Form. Einzelheiten in `docs/milestone-9c.md`.

## Entscheidung: Wunschlisten, Schematics, Ports und Straßennetz (16.12.2026, Entwurf)

Im Gespräch mit dem Repo-Besitzer festgelegt (Einzelheiten in `docs/entwurf-v2.md`, Abschnitt 40, noch nichts umgesetzt):
1. **Wunschlisten** an jedem Feature (Ziel, min, max, Pflicht, Wahrscheinlichkeit), Standard am Typ, im Dokument überschreibbar, pro Ziel zusammengeführt. Pflicht heißt nur "zuerst Platz", ein Elternteil hängt nie von später erzeugten Kindern ab. Die Menge ist beim Generieren durch den Platz begrenzt, von Hand eingetragene Wünsche geben eine Warnung.
2. **`need` mit Alternativen** (Markt, Mine oder fahrender Händler); ein Kandidat mit unerfüllbarem `need` fällt beim Füllen aus, der nächste rückt nach.
3. **Kategorien sind Listen**, ein Schematic passt bei mindestens einer gemeinsamen Kategorie. **Styles** mit Bedingungen und Zeitaltern, einmal am obersten Feature gewählt und im Dokument gespeichert, von den Kindern geerbt. **Zeitalter** ist eine Welt-Einstellung, Standard `Middle Ages`, englische Namen.
4. **Schematics** haben ein eigenes Datenmodell (Palette, Blockdaten, Ports); im Dokument steht nur der Verweis, die Daten werden beim Backen in den Plan kopiert.
5. **Ports sind keine Plots.** Ein Port ist nur eine Schnittstelle (Besitzer, Richtung, Typ, Breite) und wird nur gespeichert, wenn er mit dem Besitzer zusammen mindestens 2 Verbindungen hat. Dörfer legen vorläufige Ports an, der Planer wählt aus.
6. **Straßenplaner** je Stufe, Geltungsbereich ein Kontinent; Kontinente verbindet später eine eigene Phase und nur mit passendem Brücken-Schematic. In der Siedlung zuerst die Hauptstraße, dann Plots daran, dann Seitenwege nach Nutzen und Kosten.
7. **Plots in 3D** zuerst als Prisma über das vorhandene Feld `vertical`, freie 3D-Formen mit dem Untergrund.

## Entscheidung: Tags statt Kategorien, Wünsche ohne Ort, `random wishes` (21.12.2026)

Korrektur und Ergänzung zum Eintrag vom 16.12.2026 (Einzelheiten in `docs/entwurf-v2.md`, Abschnitt 40):
1. **Keine Kategorien mehr, nur hierarchische Tags** (`farm:grain`; `tag:farm` trifft auch `farm:grain`). Was an einem Platz stehen darf, steht beim Plot oder Elternteil als erlaubte Tags. Schematics tragen Tags, die der Füller an das Feature kopiert.
2. **Wünsche der Typen nennen Tags,** nicht Typen, damit andere Erweiterungen und Styles sie erfüllen können. Das Textformat der Wünsche (`want <Ziel> [count=N | min=N max=M] [chance=P] [required]`) ist abgenommen und umgesetzt.
3. **Ort und Parameter sind optional.** Ein Feature ohne Ort ist eine Platzierungsanfrage, auch die Welt kann Wünsche haben. Dafür braucht es einen Platzierer je Typ.
4. **`random` hat drei Zustände:** `off`, `wishes` (nur ausdrücklich Verlangtes), `on`.
5. **Klippe ist kein fester Code,** sondern Bewerber für einen Küsten-Plot, den der Kontinent anbietet (Abschnitt 40.9).

## Entscheidung: Terraforming-Runde statt festem Küstenprofil (21.12.2026, Entwurf)

Auf Wunsch des Repo-Besitzers (Einzelheiten in `docs/entwurf-v2.md`, Abschnitt 41, nichts umgesetzt): Kontinente sind zuerst flach. Danach wird der ganze Kontinent lückenlos mit Plots gefüllt (erst alle Samen setzen, dann gemeinsam wachsen lassen, ein Standard-Feature füllt den Rest). Jeder Plot bekommt ein Feature mit dem Tag `terraform` (Gebirge, Plateau, Vulkan, Hügel, Küstenformen), und das Gelände entsteht aus diesen Features, die sich mit Gewicht addieren und zum Plot-Rand auf null ausklingen. Seen und Flüsse werden danach aus dem Gelände abgeleitet. Die Küste braucht überall einen Plot (Standard: weicher Strand). Plots können feature-eigen sein (der Feature-Typ bringt seine Plot-Regeln mit), neben den gemeinsamen Plot-Typen für Dorf und Ähnliches. Verworfen: Höhenkarte aus Rauschen mit Absenken bis der niedrigste Randblock auf Meereshöhe liegt (nur ein Strand, sonst Wände, nicht lokal).

