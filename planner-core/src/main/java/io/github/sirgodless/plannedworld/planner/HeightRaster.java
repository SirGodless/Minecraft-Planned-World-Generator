package io.github.sirgodless.plannedworld.planner;

import java.util.Arrays;

/**
 * Unveraenderliches Hoehenraster mit bilinearer Abfrage in Blockkoordinaten.
 *
 * <p>Das Raster ist threadsicher, weil es nach der Erzeugung nur gelesen wird (Spec, Prinzip 2).
 * Jede Zelle gehoert zu einem Quadrat aus {@code blocksPerCell} x {@code blocksPerCell} Bloecken.
 * Der Zellwert gilt fuer die Zellmitte. Ausserhalb des Rasters gilt der Randwert (clamp to edge).
 *
 * <p>Platzhalter fuer die Spikes: Die endgueltige Speicherung (Kacheln, {@code long}-Indizes, 2 Byte pro Hoehe)
 * legt Phase 2 fest.
 */
public final class HeightRaster {

	private final int cellsX;
	private final int cellsZ;
	private final int blocksPerCell;
	private final int originX;
	private final int originZ;
	private final float[] data;
	private final float min;
	private final float max;

	/**
	 * @param cellsX        Zellen in X-Richtung
	 * @param cellsZ        Zellen in Z-Richtung
	 * @param blocksPerCell Kantenlaenge einer Zelle in Bloecken
	 * @param originX       Block-X der Ecke, an der Zelle (0,0) beginnt
	 * @param originZ       Block-Z der Ecke, an der Zelle (0,0) beginnt
	 * @param data          Hoehen, Zeile fuer Zeile (Index = z * cellsX + x). Wird kopiert.
	 */
	public HeightRaster(int cellsX, int cellsZ, int blocksPerCell, int originX, int originZ, float[] data) {
		if (cellsX < 1 || cellsZ < 1) {
			throw new IllegalArgumentException("Raster braucht mindestens eine Zelle");
		}
		if (blocksPerCell < 1) {
			throw new IllegalArgumentException("blocksPerCell muss mindestens 1 sein");
		}
		if ((long) cellsX * cellsZ != data.length) {
			throw new IllegalArgumentException("data hat " + data.length + " Werte, erwartet " + (long) cellsX * cellsZ);
		}
		this.cellsX = cellsX;
		this.cellsZ = cellsZ;
		this.blocksPerCell = blocksPerCell;
		this.originX = originX;
		this.originZ = originZ;
		this.data = data.clone();
		float lo = Float.POSITIVE_INFINITY;
		float hi = Float.NEGATIVE_INFINITY;
		for (float v : this.data) {
			lo = Math.min(lo, v);
			hi = Math.max(hi, v);
		}
		this.min = lo;
		this.max = hi;
	}

	/** Hoehe an einer Blockposition, bilinear zwischen den vier naechsten Zellmitten. */
	public float sample(int blockX, int blockZ) {
		// Zellkoordinate, bei der ganzzahlige Werte genau auf Zellmitten liegen
		double fx = (blockX - originX + 0.5) / blocksPerCell - 0.5;
		double fz = (blockZ - originZ + 0.5) / blocksPerCell - 0.5;
		int x0 = (int) Math.floor(fx);
		int z0 = (int) Math.floor(fz);
		float tx = (float) (fx - x0);
		float tz = (float) (fz - z0);
		float h00 = cell(x0, z0);
		float h10 = cell(x0 + 1, z0);
		float h01 = cell(x0, z0 + 1);
		float h11 = cell(x0 + 1, z0 + 1);
		float top = h00 + (h10 - h00) * tx;
		float bottom = h01 + (h11 - h01) * tx;
		return top + (bottom - top) * tz;
	}

	/** Zellwert mit Randklammerung. */
	public float cell(int cellX, int cellZ) {
		int x = Math.min(Math.max(cellX, 0), cellsX - 1);
		int z = Math.min(Math.max(cellZ, 0), cellsZ - 1);
		return data[z * cellsX + x];
	}

	public int cellsX() {
		return cellsX;
	}

	public int cellsZ() {
		return cellsZ;
	}

	public int blocksPerCell() {
		return blocksPerCell;
	}

	public int originX() {
		return originX;
	}

	public int originZ() {
		return originZ;
	}

	/** Kleinster Zellwert. Obere und untere Schranke aller Abfragen. */
	public float minValue() {
		return min;
	}

	/** Groesster Zellwert. */
	public float maxValue() {
		return max;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof HeightRaster r
				&& cellsX == r.cellsX && cellsZ == r.cellsZ && blocksPerCell == r.blocksPerCell
				&& originX == r.originX && originZ == r.originZ && Arrays.equals(data, r.data);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(data) * 31 + cellsX;
	}
}
