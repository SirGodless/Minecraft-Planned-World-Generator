package io.github.sirgodless.plannedworld.core.terrain;

/** Receives blocks column by column as runs. The adapter writes them into its chunks. */
public interface ColumnSink {

	/** Sets the blocks {@code yFrom} to {@code yTo - 1} of the column (x, z) to the palette number. */
	void run(int x, int z, int yFrom, int yTo, int block);
}
