package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.field.FieldDef;
import java.util.ArrayList;
import java.util.List;

/**
 * Tile pyramid (design doc, section 12): level 0 is the field itself, every further level combines 2 x 2 cells
 * into a mean, until the side fits into one tile.
 */
public final class Pyramid {

	private Pyramid() {
	}

	/** Number of levels (at least 1) for a side length in cells. */
	public static int levelsFor(int cellsPerSide) {
		int levels = 1;
		int cells = cellsPerSide;
		while (cells > TiledField.TILE) {
			cells = (cells + 1) / 2;
			levels++;
		}
		return levels;
	}

	/** Builds all levels, level 0 is {@code base}. */
	public static List<TiledField> build(TiledField base, FieldDef def, long worldSize) {
		List<TiledField> levels = new ArrayList<>();
		levels.add(base);
		if (def.sparse()) {
			return levels; // sparse fields only have the fine level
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
