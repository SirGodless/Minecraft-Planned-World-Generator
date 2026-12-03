package io.github.sirgodless.plannedworld.core.terrain;

/** Nimmt Bloecke spaltenweise als Laeufe entgegen. Der Adapter schreibt sie in seine Chunks. */
public interface ColumnSink {

	/** Setzt die Bloecke {@code yFrom} bis {@code yTo - 1} der Spalte (x, z) auf die Palettennummer. */
	void run(int x, int z, int yFrom, int yTo, int block);
}
