package io.github.sirgodless.plannedworld.planner;

import java.util.stream.IntStream;

/** Stufe A, Schritte 2 (Niederschlag, Temperatur) und 3 (Feuchte, Biome). */
final class ClimateStage {

	private ClimateStage() {
	}

	/** Breitengrad 0 (Aequator) bis 1 (Pol), als periodische Dreieckswelle ueber die Nord-Sued-Achse. */
	private static double latitude(double wz, double zoneLen, double offset) {
		double t = ((wz + offset) / zoneLen) % 2.0;
		return t < 1.0 ? t : 2.0 - t;
	}

	/**
	 * Breitengrad mit grossraeumiger Verwirbelung: Die Klimagrenzen laufen nicht schnurgerade von Ost nach West, sondern schwingen
	 * (Amplitude etwa ein Drittel der Zonenlaenge).
	 */
	private static double warpedLatitude(long seed, double wx, double wz, double zoneLen, double offset) {
		double warp = 0.60 * zoneLen * Noise.fbm(seed, wx / (zoneLen * 0.5), wz / (zoneLen * 0.5), 4, 0.55);
		return latitude(wz + warp, zoneLen, offset);
	}

	/** Temperatur 0 (eiskalt) bis 1 (heiss): Breitengrad, Hoehe und etwas Rauschen. */
	static float[] temperature(PlanConfig c, float[] h) {
		final int n = c.gridSize();
		final double cell = c.cellSizeBlocks();
		final double zoneLen = c.climateZoneBlocks() * c.terrainScale();
		final double offset = Noise.unit(c.seed(), 32) * 2.0 * zoneLen;
		final long sT = Noise.derive(c.seed(), 33);
		final double sea = c.seaLevel();
		final float[] t = new float[n * n];
		final long sLat = Noise.derive(c.seed(), 37);
		IntStream.range(0, n).parallel().forEach(z -> {
			double wz = (z + 0.5) * cell;
			for (int x = 0; x < n; x++) {
				double wx = (x + 0.5) * cell;
				double lat = warpedLatitude(sLat, wx, wz, zoneLen, offset);
				double base = 1.0 - 0.80 * StrictMath.pow(lat, 1.25);
				double v = base + 0.07 * Noise.fbm(sT, wx / (zoneLen * 0.8), wz / (zoneLen * 0.8), 3, 0.5);
				double elevation = h[z * n + x] - sea;
				if (elevation > 0) {
					v -= 0.0036 * elevation;
				}
				t[z * n + x] = (float) Noise.clamp(v, 0.0, 1.0);
			}
		});
		return t;
	}

	/**
	 * Niederschlag 0 bis etwa 1: Wind von Westen nimmt ueber dem Meer Feuchte auf, verliert sie ueber Land und regnet sich an Bergen ab (Regenschatten).
	 * Dazu kommt ein Breitengradanteil (feucht am Aequator, trocken in den Subtropen).
	 */
	static float[] precipitation(PlanConfig c, float[] h) {
		final int n = c.gridSize();
		final double cell = c.cellSizeBlocks();
		final double zoneLen = c.climateZoneBlocks() * c.terrainScale();
		final double offset = Noise.unit(c.seed(), 32) * 2.0 * zoneLen;
		final long sP = Noise.derive(c.seed(), 34);
		final double sea = c.seaLevel();
		final double pickup = 1.0 - StrictMath.exp(-cell / 600.0);
		final double decay = StrictMath.exp(-cell / 2500.0);
		final float[] p = new float[n * n];
		final long sLat = Noise.derive(c.seed(), 37);
		IntStream.range(0, n).parallel().forEach(z -> {
			double wz = (z + 0.5) * cell;
			double m = 0.55;
			double prevH = h[z * n];
			for (int x = 0; x < n; x++) {
				int i = z * n + x;
				double lat = warpedLatitude(sLat, (x + 0.5) * cell, wz, zoneLen, offset);
				double zonal = 0.5 + 0.5 * StrictMath.cos(lat * Math.PI * 1.5);
				double hh = h[i];
				double rain;
				if (hh < sea) {
					m += (1.0 - m) * pickup;
					rain = 0.35;
				} else {
					double lift = Noise.clamp(Math.max(0.0, hh - prevH) / cell * 1.4, 0.0, 0.45);
					double extra = m * lift;
					rain = 0.15 + 0.5 * m + 2.0 * extra;
					m = Math.max(0.03, m * decay - extra);
				}
				prevH = hh;
				double wx = (x + 0.5) * cell;
				double v = 0.55 * Math.min(rain, 1.2) + 0.45 * zonal + 0.12 * Noise.fbm(sP, wx / (zoneLen * 0.6), wz / (zoneLen * 0.6), 3, 0.5);
				p[i] = (float) Noise.clamp(v, 0.0, 1.2);
			}
		});
		return p;
	}

	/** Feuchte 0 bis 1: Niederschlag plus Naehe zu Wasser (Fluesse, Seen, Meer). Wueste entsteht so nie am Fluss. */
	static float[] moisture(PlanConfig c, float[] precip, float[] distToWaterCells) {
		final int n = c.gridSize();
		final double cell = c.cellSizeBlocks();
		float[] m = new float[n * n];
		IntStream.range(0, n * n).parallel().forEach(i -> {
			double nearWater = StrictMath.exp(-distToWaterCells[i] * cell / 70.0);
			m[i] = (float) Noise.clamp(0.8 * precip[i] + 0.34 * nearWater, 0.0, 1.0);
		});
		return m;
	}

	/** Biom-Index pro Zelle nach der Regeltabelle. */
	static byte[] classify(PlanConfig c, BiomeTable table, float[] h, float[] temperature, float[] moisture) {
		final int n = c.gridSize();
		final double sea = c.seaLevel();
		final double cell = c.cellSizeBlocks();
		final long sJ = Noise.derive(c.seed(), 35);
		final long sK = Noise.derive(c.seed(), 36);
		byte[] b = new byte[n * n];
		// Etwas Rauschen auf Temperatur und Feuchte, damit Biomgrenzen nicht glatten Konturen (zum Beispiel der Entfernung zum Fluss) folgen
		IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				int i = z * n + x;
				double wx = (x + 0.5) * cell;
				double wz = (z + 0.5) * cell;
				double t = temperature[i] + 0.05 * Noise.fbm(sJ, wx / 200.0, wz / 200.0, 4, 0.6);
				double m = moisture[i] + 0.14 * Noise.fbm(sK, wx / 160.0, wz / 160.0, 4, 0.6);
				// Nach dem Rauschen wieder in den Bereich der Regeltabelle: sonst passt bei Werten unter 0 oder ueber 1 keine Regel
				b[i] = (byte) table.classify(Noise.clamp(t, 0.0, 1.0), Noise.clamp(m, 0.0, 1.0), h[i] - sea);
			}
		});
		return b;
	}
}
