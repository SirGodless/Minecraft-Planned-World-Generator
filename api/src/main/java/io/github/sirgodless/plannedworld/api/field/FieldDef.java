package io.github.sirgodless.plannedworld.api.field;

import io.github.sirgodless.plannedworld.api.Id;

/**
 * Registration of a field (a layer on the grid, design doc, section 10).
 *
 * <p>{@code sparse}: fine field that only has tiles where features act (design doc, section 12). It has
 * smaller tiles, no pyramid, and is estimated by the area of the feature bounds.
 */
public record FieldDef(Id id, int cellBlocks, double defaultValue, boolean sparse) {

	/** Edge length of a tile in cells for dense fields. */
	public static final int DENSE_TILE = 256;

	/** Edge length of a tile in cells for sparse fields. */
	public static final int SPARSE_TILE = 64;

	public FieldDef {
		if (cellBlocks <= 0) {
			throw new IllegalArgumentException("Cell size must be positive");
		}
		if (!Double.isFinite(defaultValue)) {
			throw new IllegalArgumentException("Default value not finite");
		}
	}

	/** Dense field over the whole world. */
	public FieldDef(Id id, int cellBlocks, double defaultValue) {
		this(id, cellBlocks, defaultValue, false);
	}

	public int tileCells() {
		return sparse ? SPARSE_TILE : DENSE_TILE;
	}
}
