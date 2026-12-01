# Offene Punkte (vorgemerkt, nicht umgesetzt)

Stand: 01.12.2026. Beides wurde für die Planung vorgemerkt. Es ist noch nichts davon implementiert.

## 1. Zu viel Wasser im Kontinent: Menge einstellbar machen

**Beobachtung:** Auf den Karten (zum Beispiel Seed 17 und 3 bei Weltgröße 16384) liegt viel Wasser im Land.

**Mögliche Quellen** (vor dem Ändern messen, nicht raten): 
- Seen: bis zu über 100 je Welt, Anteil etwa 2 bis 3 % der Zellen. Steuern: `lakeMinDepth` (3,5 Blöcke) und `lakeMinAreaBlocks2` (8.000 Blöcke²).
- Flüsse: bis zu rund 260 je 16384er-Welt. Steuert `riverSourceAreaBlocks2` (50.000).
- Buchten und Binnenmeere: Das feine Küstenrauschen (`0.22 * detail` in `TerrainStage`) schneidet Wasser ins Land. Auch Meer, das nicht mit dem Weltrand-Meer zusammenhängt, zählt als Meer.

**Vorschlag:**
1. Erst messen: Wasseranteil im Landesinneren je Seed aufschlüsseln in Seen, Flussfläche, Buchten und abgeschlossene Binnenmeere.
2. Einstellbar machen: 
   - `lakeAmount` (0 bis 1): skaliert Mindesttiefe und Mindestfläche der Seen. Optional nur die größten X % behalten.
   - `riverDensity` (0 bis 1): skaliert die Quellfläche.
   - `inlandWater` (0 bis 1): Stärke des Küstenrauschens und Umgang mit abgeschlossenem Meer (zu Land machen, zu See machen oder lassen).
   - Eine gemeinsame Stellschraube `water` (CLI `--water`), die die drei zusammen skaliert. Die Einzelwerte bleiben einstellbar.
3. Standardwerte so setzen, dass der Wasseranteil im Land spürbar sinkt (Zielwert zusammen mit dem Besitzer festlegen).
4. Tests: Wasseranteil im Land liegt für mehrere Seeds in einem Bereich. Mehr `water` ergibt mehr Wasser. Planformat erhöhen und Referenzprüfsumme neu setzen.

## 2. Straßen sollen Wasser meiden und es nur bei Bedarf queren (keine Brücken direkt hintereinander)

**Stand:**
- Die Pfadsuche gibt Flusszellen Zusatzkosten von `bridgeCostFactor * Flussbreite` (8 Blöcke je Block Breite). Ein 6 Blöcke breiter Fluss kostet also nur 48 Blöcke Umweg-Äquivalent. Jeder Umweg, der länger ist, verliert.
- Bei dichten Flüssen und langen Straßen (Siedlungsabstand 2500) queren Straßen deshalb oft. Gemessen: Welt 16384 mit Abstand 640: 120 bis 152 Querungen auf 138 bis 186 Straßen, bis zu 4 Querungen je Straße. Mit Abstand 2500 (Seed 3): 63 Querungen auf 15 Straßen.
- Seen und Meer sind gesperrt, das ist in Ordnung.

**Vorschlag:**
1. **Fixe Kosten je Querung:** Wenn der Pfad von einer Nicht-Flusszelle auf eine Flusszelle tritt, kommt ein Grundbetrag dazu (zum Beispiel 150 bis 300 Block-Äquivalente), zusätzlich zur Breite. Das geht ohne zusätzlichen Zustand in A*, weil der Schritt Start- und Zielzelle kennt.
2. **Abstand zwischen Querungen:** Zwei Querungen derselben Straße näher als ein Mindestabstand (Vorschlag 150 bis 250 Blöcke) sollen vermieden werden. Ansatz: Nach A* Querungen zählen. Gibt es zu dichte Paare, die betroffenen Flusszellen teurer machen und die Straße neu suchen (höchstens 2 bis 3 Durchläufe). Alternativ die Straße am Ufer entlang führen, bis eine einzige Querung reicht.
3. **Einstellbar:** `bridgeCostFactor` (besteht), neu `bridgeBaseCost` und `minCrossingDistance`.
4. **Zusammenhang mit Punkt 1:** Weniger Flüsse und Seen im Land (Punkt 1) vermindert auch die Querungen. Beides zusammen messen.
5. **Messgrößen und Tests:** Querungen je Straße (Mittel, Höchstwert), Anteil der Straßen ohne Querung, Zahl der Querungspaare unter dem Mindestabstand (Ziel: 0 außer unvermeidbar). Straßen dürfen weiter jede Siedlung einer Landmasse verbinden (der Test `roadsConnectSettlementsOfTheSameLandmass` bleibt grün). Planformat erhöhen und Referenzprüfsumme neu setzen.

**Risiko:** Zu hohe Querungskosten lassen Straßen weite Umwege machen oder Siedlungen unverbunden lassen. Deshalb die Kosten über eine Obergrenze für den Umweg begrenzen und an mehreren Seeds prüfen.

## Weitere offene Punkte (aus früheren Ständen)
- Planer an den Chunk-Generator anschließen (spielbare Welt nach Plan).
- Stufe B: Gelände um Flüsse und Straßen formen, Nebenflüsse, Kacheln, Speicher.
- Echten Vanilla-Client gegen die Mod testen (Spike 8).
