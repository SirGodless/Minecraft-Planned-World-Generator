package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.FieldDef;
import java.util.ArrayList;
import java.util.List;

/**
 * Kachelpyramide (Entwurf, Abschnitt 12): Stufe 0 ist das Feld selbst, jede weitere Stufe fasst 2 x 2 Zellen
 * zu einem Mittelwert zusammen, bis die Seite in eine Kachel passt.
 */
public final class Pyramid {

	private Pyramid() {
	}

	/** Anzahl der Stufen (mindestens 1) fuer eine Seitenlaenge in Zellen. */
	public static int levelsFor(int cellsPerSide) {
		int levels = 1;
		int cells = cellsPerSide;
		while (cells > TiledField.TILE) {
			cells = (cells + 1) / 2;
			levels++;
		}
		return levels;
	}

	/** Baut alle Stufen, Stufe 0 ist {@code base}. */
	public static List<TiledField> build(TiledField base, FieldDef def, long worldSize) {
		List<TiledField> levels = new ArrayList<>();
		levels.add(base);
		if (def.sparse()) {
			return levels; // duenne Felder haben nur die feine Stufe
		}
		TiledField current = base;
		int count = levelsFor(base.cellsPerSide());
		for (int level = 1; level < count; level++) {
			FieldDef coarser = new FieldDef(def.id(), def.cellBlocks() << level, def.defaultValue());
			TiledField next = new TiledField(coarser, worldSize, 1);
			int n = next.cellsPerSide();
			int fine = current.cellsPerSide();
			for (int cz = 0; cz < n; cz++) {
				for (int cx = 0; cx < n; cx++) {
					double sum = 0;
					int k = 0;
					for (int dz = 0; dz < 2; dz++) {
						for (int dx = 0; dx < 2; dx++) {
							int fx = cx * 2 + dx;
							int fz = cz * 2 + dz;
							if (fx < fine && fz < fine) {
								sum += current.get(fx, fz);
								k++;
							}
						}
					}
					next.set(cx, cz, sum / k);
				}
			}
			levels.add(next);
			current = next;
		}
		return levels;
	}
}
