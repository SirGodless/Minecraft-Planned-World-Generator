package io.github.sirgodless.plannedworld.api.field;

import io.github.sirgodless.plannedworld.api.Id;

/**
 * Field as a grid of tiles. Cell (cx, cz) covers the world starting at
 * {@code -worldSize/2 + cx * cellBlocks}. Access outside the world reads the default value.
 */
public interface FieldGrid {

	Id id();

	int cellBlocks();

	int cellsPerSide();

	double get(int cx, int cz);

	void set(int cx, int cz, double value);

	/** Bilinear query at a world position (cell centers as sample points). */
	double sample(double x, double z);

	/** Value of the cell that contains the world position (no interpolation). Outside the world the default value. */
	double nearest(double x, double z);

	/** Sets every cell from its center position. The result does not depend on the thread count. */
	void fill(CellFunction f);
}
