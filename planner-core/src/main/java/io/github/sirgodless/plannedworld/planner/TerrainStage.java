package io.github.sirgodless.plannedworld.planner;

import java.util.stream.IntStream;

/** Stufe A, Schritt 1: grobe Hoehen und Landmaske. Rein funktional pro Zelle, daher unabhaengig von Reihenfolge und Threads. */
final class TerrainStage {

	/** Exponent der Randform: 2 waere ein Kreis, grosse Werte nahe 8 ein Quadrat. */
	private static final double EDGE_POWER = 2.4;
	/** Verschiebt die Land-Meer-Grenze. Kleiner heisst mehr Meer. */
	private static final double LAND_BIAS = 0.2;
	/** Staerke der Kuestenverwirbelung als Anteil des Uebergangs am Rand. */
	private static final double COAST_NOISE = 0.7;

	private TerrainStage() {
	}

	/** Zielhoehe (Y) pro Zelle. Meer liegt unter dem Meeresspiegel, Land mindestens 0,5 Bloecke darueber. */
	static float[] generate(PlanConfig c) {
		final int n = c.gridSize();
		final double cell = c.cellSizeBlocks();
		final double world = c.worldSizeBlocks();
		final double scale = c.terrainScale();
		final double sea = c.seaLevel();
		final double contSize = c.continentSizeBlocks() * scale;
		final double rangeSize = c.mountainRangeSizeBlocks() * scale;
		final double hillSize = c.hillSizeBlocks() * scale;
		final double regionSize = contSize * 0.7;
		final double margin = c.coastMarginBlocks();
		final double mountAmp = Math.min(c.maxMountainHeight() * scale, c.maxHeightY() - sea - 8.0);
		final long sWarp = Noise.derive(c.seed(), 1);
		final long sCont = Noise.derive(c.seed(), 2);
		final long sHill = Noise.derive(c.seed(), 3);
		final long sMask = Noise.derive(c.seed(), 4);
		final long sRidge = Noise.derive(c.seed(), 5);
		final long sCoast = Noise.derive(c.seed(), 6);
		final double coastWave = Math.min(0.45 * world, 1.4 * contSize);
		final float[] h = new float[n * n];
		IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				double wx = (x + 0.5) * cell;
				double wz = (z + 0.5) * cell;
				double warpX = 0.30 * contSize * Noise.fbm(sWarp, wx / contSize * 1.7, wz / contSize * 1.7, 3, 0.5);
				double warpZ = 0.30 * contSize * Noise.fbm(sWarp + 101, wx / contSize * 1.7 + 31.0, wz / contSize * 1.7 - 17.0, 3, 0.5);
				double cont = Noise.fbm(sCont, (wx + warpX) / contSize, (wz + warpZ) / contSize, 5, 0.52);
				// Rand: abgerundetes Quadrat (Superellipse) statt Quadrat, dazu eine verwirbelte Kuestenlinie.
				// So bestimmt das Rauschen, wo Land ist, und die Kueste folgt nicht den Kanten der Welt.
				double u = Math.abs(2.0 * wx / world - 1.0);
				double vz = Math.abs(2.0 * wz / world - 1.0);
				double r = StrictMath.pow(StrictMath.pow(u, EDGE_POWER) + StrictMath.pow(vz, EDGE_POWER), 1.0 / EDGE_POWER);
				double coastNoise = COAST_NOISE * margin * Noise.fbm(sCoast, wx / coastWave, wz / coastWave, 4, 0.5);
				double edgeDist = (1.0 - r) * 0.5 * world + coastNoise;
				double e = Noise.smoothstep(0.0, 1.0, edgeDist / margin);
				double v = -1.0 + (cont + LAND_BIAS + 1.0) * e;
				double height;
				if (v <= 0.0) {
					double depth = Noise.smoothstep(0.0, 0.8, -v);
					height = sea - 2.0 - 40.0 * StrictMath.pow(depth, 0.8);
				} else {
					double inland = Math.min(1.0, v);
					double ramp = Noise.smoothstep(0.0, 0.10, v);
					double low = sea + 0.5 + 34.0 * StrictMath.pow(inland, 0.9);
					double hills = 15.0 * Noise.fbm(sHill, wx / hillSize, wz / hillSize, 4, 0.5) * ramp;
					double region = Noise.smoothstep(0.05, 0.5, Noise.fbm(sMask, wx / regionSize, wz / regionSize, 3, 0.5) + 0.25);
					double ridge = Noise.ridged(sRidge, wx / rangeSize, wz / rangeSize, 5);
					double mountains = mountAmp * StrictMath.pow(ridge, 1.5) * region * Noise.smoothstep(0.12, 0.45, inland);
					height = Math.max(sea + 0.5, low + hills + mountains);
				}
				h[z * n + x] = (float) Math.min(Math.max(height, 2.0), c.maxHeightY() - 4.0);
			}
		});
		return h;
	}

	/** Hangneigung (Anstieg je Block) mit zentralen Differenzen. */
	static float[] slope(float[] h, int n, double cell) {
		float[] s = new float[n * n];
		IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				int xl = Math.max(x - 1, 0);
				int xr = Math.min(x + 1, n - 1);
				int zu = Math.max(z - 1, 0);
				int zd = Math.min(z + 1, n - 1);
				double dx = (h[z * n + xr] - h[z * n + xl]) / ((xr - xl) * cell);
				double dz = (h[zd * n + x] - h[zu * n + x]) / ((zd - zu) * cell);
				s[z * n + x] = (float) StrictMath.sqrt(dx * dx + dz * dz);
			}
		});
		return s;
	}

	/** Mittelwert in einem Quadrat mit Radius r Zellen (Randzellen werden wiederholt). */
	static float[] boxBlur(float[] a, int n, int r) {
		if (r <= 0) {
			return a.clone();
		}
		float[] tmp = new float[n * n];
		float[] out = new float[n * n];
		float w = 2 * r + 1;
		IntStream.range(0, n).parallel().forEach(z -> {
			int row = z * n;
			double sum = 0;
			for (int x = -r; x <= r; x++) {
				sum += a[row + Math.min(Math.max(x, 0), n - 1)];
			}
			for (int x = 0; x < n; x++) {
				tmp[row + x] = (float) (sum / w);
				sum += a[row + Math.min(x + r + 1, n - 1)] - a[row + Math.max(x - r, 0)];
			}
		});
		IntStream.range(0, n).parallel().forEach(x -> {
			double sum = 0;
			for (int z = -r; z <= r; z++) {
				sum += tmp[Math.min(Math.max(z, 0), n - 1) * n + x];
			}
			for (int z = 0; z < n; z++) {
				out[z * n + x] = (float) (sum / w);
				sum += tmp[Math.min(z + r + 1, n - 1) * n + x] - tmp[Math.max(z - r, 0) * n + x];
			}
		});
		return out;
	}
}
