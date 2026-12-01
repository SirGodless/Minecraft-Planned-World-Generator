package io.github.sirgodless.plannedworld.planner;

import java.util.ArrayList;
import java.util.List;

/**
 * Blockgenaue Abfrage des Plans pro Spalte: oberster fester Block und Wasserstand. Reines Java, von beliebig vielen Threads lesbar.
 *
 * <p>Das Hoehenraster des Plans hat keine Flussbetten. Hier werden sie aus den geformten Flusslinien in die Spalte geschnitten:
 * Im Flussbett liegt der Grund {@code Tiefe} unter dem Wasserstand, am Ufer steigt das Gelaende weich bis zur Planhoehe an.
 * Koordinaten sind Plan-Blockkoordinaten (Ursprung Nordwestecke der Welt).
 */
public final class ColumnSampler {

	/** Wert fuer "kein Wasser in dieser Spalte". */
	public static final int NO_WATER = Integer.MIN_VALUE / 2;

	private static final int INDEX_CELL = 64;

	private final Plan plan;
	private final int seaLevel;
	private final int gridCells;
	// Segmente aller Fluesse, flach abgelegt
	private final double[] ax;
	private final double[] az;
	private final double[] bx;
	private final double[] bz;
	private final float[] wa;
	private final float[] wb;
	private final float[] la;
	private final float[] lb;
	// Raster der Segmente (CSR)
	private final int[] cellStart;
	private final int[] cellSegments;

	public ColumnSampler(Plan plan) {
		this.plan = plan;
		this.seaLevel = plan.config().seaLevel();
		double world = plan.config().worldSizeBlocks();
		this.gridCells = (int) Math.ceil(world / INDEX_CELL) + 1;
		List<double[]> segs = new ArrayList<>();
		for (Plan.River r : plan.rivers()) {
			for (int i = 0; i + 1 < r.x().length; i++) {
				segs.add(new double[] {r.x()[i], r.z()[i], r.x()[i + 1], r.z()[i + 1], r.width()[i], r.width()[i + 1], r.waterLevel()[i], r.waterLevel()[i + 1]});
			}
		}
		int m = segs.size();
		ax = new double[m];
		az = new double[m];
		bx = new double[m];
		bz = new double[m];
		wa = new float[m];
		wb = new float[m];
		la = new float[m];
		lb = new float[m];
		int[] count = new int[gridCells * gridCells + 1];
		int[] segmentsOfCells = null;
		for (int pass = 0; pass < 2; pass++) {
			int[] fill = pass == 1 ? count.clone() : null;
			for (int s = 0; s < m; s++) {
				double[] g = segs.get(s);
				if (pass == 0) {
					ax[s] = g[0];
					az[s] = g[1];
					bx[s] = g[2];
					bz[s] = g[3];
					wa[s] = (float) g[4];
					wb[s] = (float) g[5];
					la[s] = (float) g[6];
					lb[s] = (float) g[7];
				}
				double reach = Math.max(g[4], g[5]) * 0.5 + bank(Math.max(g[4], g[5]));
				int x0 = cellIndex(Math.min(g[0], g[2]) - reach);
				int x1 = cellIndex(Math.max(g[0], g[2]) + reach);
				int z0 = cellIndex(Math.min(g[1], g[3]) - reach);
				int z1 = cellIndex(Math.max(g[1], g[3]) + reach);
				for (int cz = z0; cz <= z1; cz++) {
					for (int cx = x0; cx <= x1; cx++) {
						int c = cz * gridCells + cx;
						if (pass == 0) {
							count[c + 1]++;
						} else {
							segmentsOfCells[fill[c]++] = s;
						}
					}
				}
			}
			if (pass == 0) {
				for (int c = 0; c < gridCells * gridCells; c++) {
					count[c + 1] += count[c];
				}
				segmentsOfCells = new int[count[gridCells * gridCells]];
			}
		}
		this.cellStart = count;
		this.cellSegments = segmentsOfCells;
	}

	private int cellIndex(double block) {
		return Math.min(Math.max((int) Math.floor(block / INDEX_CELL), 0), gridCells - 1);
	}

	private static double bank(double width) {
		return Math.max(8.0, 0.8 * width);
	}

	private static double depth(double width) {
		return Math.min(Math.max(0.12 * width, 1.5), 5.0);
	}

	public Plan plan() {
		return plan;
	}

	/**
	 * Fragt eine Spalte ab.
	 *
	 * @param out Laenge mindestens 3. {@code out[0]}: oberster fester Block (Y). {@code out[1]}: Wasserstand, Wasser fuellt alle Bloecke mit y kleiner als dieser Wert,
	 *            {@link #NO_WATER} wenn die Spalte trocken ist. {@code out[2]}: 1, wenn die Spalte im Flussbett liegt, sonst 0.
	 */
	public void sample(double px, double pz, int[] out) {
		double h = plan.heightAt(px, pz);
		double surface = h;
		int water = NO_WATER;

		// Meer: alles Gelaende unter dem Meeresspiegel steht unter Wasser
		if (h < seaLevel) {
			water = seaLevel;
		}

		// Seen: Wasserstand der Seezellen um die Position
		double cs = plan.cellSizeBlocks();
		int cx0 = (int) Math.floor(px / cs - 0.5);
		int cz0 = (int) Math.floor(pz / cs - 0.5);
		for (int dz = 0; dz <= 1; dz++) {
			for (int dx = 0; dx <= 1; dx++) {
				int cx = Math.min(Math.max(cx0 + dx, 0), plan.gridSize() - 1);
				int cz = Math.min(Math.max(cz0 + dz, 0), plan.gridSize() - 1);
				if ((plan.flagsCell(cx, cz) & Plan.FLAG_LAKE) != 0) {
					float level = plan.waterLevelCell(cx, cz);
					if (h < level && Math.round(level) > water) {
						water = Math.round(level);
					}
				}
			}
		}

		// Fluesse: naechstes Segment nach Randabstand
		int cell = cellIndex(pz) * gridCells + cellIndex(px);
		double bestEdge = Double.MAX_VALUE;
		double bestW = 0;
		double bestL = 0;
		boolean inRiver = false;
		for (int k = cellStart[cell]; k < cellStart[cell + 1]; k++) {
			int s = cellSegments[k];
			double dx = bx[s] - ax[s];
			double dz = bz[s] - az[s];
			double l2 = dx * dx + dz * dz;
			double t = l2 == 0 ? 0 : Math.min(Math.max(((px - ax[s]) * dx + (pz - az[s]) * dz) / l2, 0.0), 1.0);
			double qx = ax[s] + t * dx - px;
			double qz = az[s] + t * dz - pz;
			double d = Math.sqrt(qx * qx + qz * qz);
			double w = wa[s] + t * (wb[s] - wa[s]);
			double edge = d - 0.5 * w;
			if (edge < bestEdge) {
				bestEdge = edge;
				bestW = w;
				bestL = la[s] + t * (lb[s] - la[s]);
			}
		}
		if (bestEdge < bank(bestW)) {
			double depth = depth(bestW);
			double bed = bestL - depth;
			if (bestEdge <= 0) {
				inRiver = true;
				surface = Math.min(surface, bed);
				water = Math.max(water, (int) Math.round(bestL));
			} else {
				double s = bestEdge / bank(bestW);
				double smooth = s * s * (3.0 - 2.0 * s);
				surface = Math.min(surface, bed + (surface - bed) * smooth);
			}
		}

		int top = (int) Math.ceil(surface) - 1;
		if (water != NO_WATER && water - 1 <= top) {
			water = NO_WATER;
		}
		out[0] = top;
		out[1] = water;
		out[2] = inRiver ? 1 : 0;
	}
}
