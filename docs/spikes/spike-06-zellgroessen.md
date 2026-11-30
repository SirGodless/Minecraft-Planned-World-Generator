# Spike 6: Zellgrößen der Vanilla-Noise-Settings

**Status:** beantwortet (statisch, aus den Vanilla-Daten von 26.3). Die Annahme der Spec stimmt für 26.3 nicht mehr.

## Frage

Welche Zellgrößen nutzen die Vanilla-`noise_settings` (`size_horizontal`, `size_vertical`) tatsächlich?

## Methode

Datengenerator aus dem offiziellen Server-Jar 26.3 (`--reports --server`).
SHA-1 des Jars: `33680f5f2ac32864d6d7cf5e56a705fdb3e05f4c` (stimmt mit Mojangs Versionsmanifest überein).

## Ergebnis

1. In 26.3 enthält das Feld `noise` der Noise Settings **nur noch `min_y` und `height`** (Overworld: -64 und 384).
   `size_horizontal` und `size_vertical` kommen in keiner einzigen Worldgen-JSON mehr vor.
2. Die Zellgröße steht jetzt **an der jeweiligen `interpolated`-Dichtefunktion** als `cell_size_xz` und `cell_size_y`:

   | Funktion | `cell_size_xz` | `cell_size_y` |
   | --- | --- | --- |
   | `overworld/final_density` (auch `amplified`, `large_biomes`) | 4 | 8 |
   | `overworld/caves/noodle`, `overworld/ore_vein/mask`, `overworld/ore_vein/toggle` | 4 | 8 |
   | `overworld/chunk_surface_level` (auch `amplified`, `large_biomes`) | 16 | 1 |

   `preliminary_surface_level` hat zusätzlich `cell_height: 8`.
3. Die Hauptgelände-Zelle ist damit **4 × 4 × 8 Blöcke** (x/z × y). Das entspricht dem früheren Wert aus `size_horizontal` = 1 und `size_vertical` = 2.

## Folgen für die Mod

- Die Zellgröße ist keine globale Einstellung mehr. Unsere eigenen Dichtefunktionen wählen sie über den `interpolated`-Wrapper selbst. Das macht Spike 6 weniger riskant: Wir sind nicht an 4 × 8 gebunden.
- Weiter gilt: Alles unterhalb der Zellgröße (Straßenbelag, Brücken, Flusswasser) gehört in die blockgenaue Stufe nach der Dichte.
- Die Spec (Prinzip 4, Plattform) sollte angepasst werden: "size_horizontal x 4" ist für 26.x überholt.
- Konfigurierbarer Höhenbereich: `noise.min_y` und `noise.height` sind weiterhin die zwei Werte, aus denen sich der Bereich ableitet.
