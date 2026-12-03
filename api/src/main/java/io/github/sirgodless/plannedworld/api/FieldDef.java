package io.github.sirgodless.plannedworld.api;

/**
 * Registrierung eines Feldes (Schicht auf dem Raster, Entwurf, Abschnitt 10).
 *
 * <p>{@code sparse}: Feines Feld, das nur dort Kacheln hat, wo Features wirken (Entwurf, Abschnitt 12). Es hat
 * kleinere Kacheln, keine Pyramide und wird in der Schaetzung nach der Flaeche der Feature-Bereiche gerechnet.
 */
public record FieldDef(Id id, int cellBlocks, double defaultValue, boolean sparse) {

	/** Kantenlaenge einer Kachel in Zellen bei dichten Feldern. */
	public static final int DENSE_TILE = 256;

	/** Kantenlaenge einer Kachel in Zellen bei duennen Feldern. */
	public static final int SPARSE_TILE = 64;

	public FieldDef {
		if (cellBlocks <= 0) {
			throw new IllegalArgumentException("Zellgroesse muss positiv sein");
		}
		if (!Double.isFinite(defaultValue)) {
			throw new IllegalArgumentException("Standardwert nicht endlich");
		}
	}

	/** Dichtes Feld ueber die ganze Welt. */
	public FieldDef(Id id, int cellBlocks, double defaultValue) {
		this(id, cellBlocks, defaultValue, false);
	}

	public int tileCells() {
		return sparse ? SPARSE_TILE : DENSE_TILE;
	}
}
