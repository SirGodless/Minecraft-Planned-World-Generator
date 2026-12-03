package io.github.sirgodless.plannedworld.api;

/**
 * Feld als Raster aus Kacheln. Zelle (cx, cz) deckt die Welt von
 * {@code -worldSize/2 + cx * cellBlocks} an ab. Zugriffe ausserhalb der Welt lesen den Standardwert.
 */
public interface FieldGrid {

	Id id();

	int cellBlocks();

	int cellsPerSide();

	double get(int cx, int cz);

	void set(int cx, int cz, double value);

	/** Bilineare Abfrage an einer Weltposition (Zellmitten als Stuetzstellen). */
	double sample(double x, double z);

	/** Wert der Zelle, in der die Weltposition liegt (keine Interpolation). Ausserhalb der Welt der Standardwert. */
	double nearest(double x, double z);

	/** Setzt jede Zelle aus ihrer Mittelpunktposition. Ergebnis haengt nicht von der Threadzahl ab. */
	void fill(CellFunction f);
}
