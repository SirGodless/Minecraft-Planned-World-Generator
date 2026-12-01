package io.github.sirgodless.plannedworld.planner;

import java.util.stream.IntStream;

/** Stufe A, Schritt 1: grobe Hoehen und Landmaske. Rein funktional pro Zelle, daher unabhaengig von Reihenfolge und Threads. */
final class TerrainStage {

	/** Exponent der Randform: 2 waere ein Kreis, grosse Werte nahe 8 ein Quadrat. */
	private static final double EDGE_POWER = 2.4;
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
		// Jeder Seed bekommt eigene Kennwerte: Kontinentgroesse, Dichte und Inselmenge schwanken, damit nicht jede Welt gleich aussieht
		final double radius = Math.min(contSize * 0.5 * (0.75 + 0.6 * Noise.unit(c.seed(), 41)), 0.17 * world);
		final double contDensity = Noise.clamp(c.continentDensity() * (0.65 + 0.7 * Noise.unit(c.seed(), 42)), 0.0, 1.0);
		final double islandDensity = Noise.clamp(c.islandDensity() * (0.3 + 1.0 * Noise.unit(c.seed(), 43)), 0.0, 1.0);
		final double coastWave = Math.min(0.45 * world, 1.4 * contSize);
		final float[] h = new float[n * n];
		IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				double wx = (x + 0.5) * cell;
				double wz = (z + 0.5) * cell;
				double warpX = 0.30 * contSize * Noise.fbm(sWarp, wx / contSize * 1.7, wz / contSize * 1.7, 3, 0.5);
				double warpZ = 0.30 * contSize * Noise.fbm(sWarp + 101, wx / contSize * 1.7 + 31.0, wz / contSize * 1.7 - 17.0, 3, 0.5);
				// Land: Kontinente und Inseln aus zwei Zufallsrastern, dazu feines Kuestenrauschen fuer Buchten und Halbinseln
				double shape = landShape(c.seed(), wx + warpX * 0.5, wz + warpZ * 0.5, radius, contDensity, islandDensity, world, margin);
				double detail = Noise.fbm(sCont, (wx + warpX) / (contSize * 0.45), (wz + warpZ) / (contSize * 0.45), 5, 0.52);
				double land = Noise.clamp(1.8 * shape - 0.04 + 0.22 * detail, -1.0, 1.0);
				// Rand: abgerundetes Quadrat (Superellipse) mit verwirbelter Kuestenlinie, davor nur ein Meeressaum
				double u = Math.abs(2.0 * wx / world - 1.0);
				double vz = Math.abs(2.0 * wz / world - 1.0);
				double r = StrictMath.pow(StrictMath.pow(u, EDGE_POWER) + StrictMath.pow(vz, EDGE_POWER), 1.0 / EDGE_POWER);
				double coastNoise = COAST_NOISE * margin * Noise.fbm(sCoast, wx / coastWave, wz / coastWave, 4, 0.5);
				double edgeDist = (1.0 - r) * 0.5 * world + coastNoise;
				double e = Noise.smoothstep(0.0, 1.0, edgeDist / margin);
				double v = -1.0 + (land + 1.0) * e;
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

	private static double unit(long h, int salt) {
		return (Noise.mix(h + salt * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
	}

	/**
	 * Landform: groesster Wert von 1 - d/r ueber alle Kontinente und Inseln in der Naehe (positiv = Land, 1 = Mitte). Kontinente und Inseln stammen aus je einem
	 * Zufallsraster (hoechstens eines je Feld, Lage, Groesse und Kuestenform per Hash), es werden nur die 3 x 3 Nachbarfelder geprueft. Das skaliert mit der
	 * Weltgroesse und ist pro Ort unabhaengig von Reihenfolge und Threads.
	 */
	static double landShape(long seed, double wx, double wz, double radius, double contDensity, double islandDensity, double world, double margin) {
		double best = -4.0;
		double gridC = radius * 1.75;
		double gridI = radius * 0.95;
		int gx = (int) Math.floor(wx / gridC);
		int gz = (int) Math.floor(wz / gridC);
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				int cx = gx + dx;
				int cz = gz + dz;
				long h = Noise.mix(seed ^ Noise.mix(cx * 0x9E3779B97F4A7C15L + cz * 0xC2B2AE3D27D4EB4FL + 11L));
				if (unit(h, 0) >= contDensity) {
					continue;
				}
				double px = (cx + 0.2 + 0.6 * unit(h, 1)) * gridC;
				double pz = (cz + 0.2 + 0.6 * unit(h, 2)) * gridC;
				double rad = radius * (0.55 + 0.65 * unit(h, 3));
				// Nahe am Weltrand wird der Kontinent kleiner, bis er hineinpasst (sonst schnitte der Randabfall ihn gerade ab). Wird er zu klein, entfaellt er.
				double fit = (Math.min(Math.min(px, pz), Math.min(world - px, world - pz)) - margin * 0.6) / 1.15;
				double fitted = Math.min(rad, fit);
				if (fitted < 0.4 * rad) {
					continue;
				}
				best = Math.max(best, blob(h, wx, wz, px, pz, fitted, 0.55, 0.0));
			}
		}
		if (islandDensity > 0) {
			int ix = (int) Math.floor(wx / gridI);
			int iz = (int) Math.floor(wz / gridI);
			for (int dz = -1; dz <= 1; dz++) {
				for (int dx = -1; dx <= 1; dx++) {
					int cx = ix + dx;
					int cz = iz + dz;
					long h = Noise.mix(seed ^ Noise.mix(cx * 0xD6E8FEB86659FD93L + cz * 0xA0761D6478BD642FL + 29L));
					if (unit(h, 0) >= islandDensity * 0.85) {
						continue;
					}
					double px = (cx + 0.15 + 0.7 * unit(h, 1)) * gridI;
					double pz = (cz + 0.15 + 0.7 * unit(h, 2)) * gridI;
					double u = unit(h, 3);
					double rad = radius * (0.07 + 0.30 * u * u);
					double fit = (Math.min(Math.min(px, pz), Math.min(world - px, world - pz)) - margin * 0.4) / 1.15;
					double fitted = Math.min(rad, fit);
					if (fitted < 0.5 * rad) {
						continue;
					}
					best = Math.max(best, blob(h, wx, wz, px, pz, fitted, 0.5, 0.12));
				}
			}
		}
		return best;
	}

	/** 1 - d/r mit einer durch Rauschen verformten Entfernung, damit der Umriss keine Ellipse ist. */
	private static double blob(long h, double wx, double wz, double px, double pz, double rad, double warp, double penalty) {
		double dx = wx - px;
		double dz = wz - pz;
		double d = Math.hypot(dx, dz);
		if (d > rad * 2.2) {
			return -2.0;
		}
		double n = Noise.fbm(h, wx / (rad * 0.8), wz / (rad * 0.8), 4, 0.55);
		return 1.0 - d * (1.0 + warp * n) / rad - penalty;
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
