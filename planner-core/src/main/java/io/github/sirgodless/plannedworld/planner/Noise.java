package io.github.sirgodless.plannedworld.planner;

/**
 * Deterministisches Rauschen ohne {@code java.util.Random} und ohne {@code Math.sin/pow/exp}, damit der Plan auf jeder Maschine
 * dasselbe Ergebnis liefert. Es werden nur exakte IEEE-Grundrechenarten und {@link StrictMath} benutzt.
 */
final class Noise {

	private Noise() {
	}

	/** SplitMix64-Mischfunktion. */
	static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** Leitet aus dem Seed einen Unter-Seed fuer eine Aufgabe ab. */
	static long derive(long seed, int salt) {
		return mix(seed ^ mix(0x9E3779B97F4A7C15L * (salt + 1L)));
	}

	/** Zufallswert in [0, 1) zu einem Seed. */
	static double unit(long seed, int salt) {
		return (mix(derive(seed, salt)) >>> 11) * 0x1.0p-53;
	}

	private static final double R = 0.7071067811865476;
	private static final double[] GX = {1.0, 0.0, -1.0, 0.0, R, -R, R, -R};
	private static final double[] GZ = {0.0, 1.0, 0.0, -1.0, R, R, -R, -R};

	private static double fade(double t) {
		return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
	}

	private static double corner(long seed, int ix, int iz, double dx, double dz) {
		int g = (int) (mix(seed + ix * 0x9E3779B97F4A7C15L + iz * 0xC2B2AE3D27D4EB4FL) >>> 61);
		return GX[g] * dx + GZ[g] * dz;
	}

	/**
	 * Gradienten-Rauschen in etwa [-1, 1]. Hat im Gegensatz zu Value-Noise keine achsenparallelen Kanten.
	 * Der Funktionsname bleibt {@code value}, damit die Aufrufer unveraendert sind.
	 */
	static double value(long seed, double x, double z) {
		int x0 = (int) Math.floor(x);
		int z0 = (int) Math.floor(z);
		double fx = x - x0;
		double fz = z - z0;
		double tx = fade(fx);
		double tz = fade(fz);
		double a = corner(seed, x0, z0, fx, fz);
		double b = corner(seed, x0 + 1, z0, fx - 1.0, fz);
		double c = corner(seed, x0, z0 + 1, fx, fz - 1.0);
		double d = corner(seed, x0 + 1, z0 + 1, fx - 1.0, fz - 1.0);
		double top = a + (b - a) * tx;
		double bottom = c + (d - c) * tx;
		return (top + (bottom - top) * tz) * 1.4142135623730951;
	}

	/** Fraktales Rauschen in etwa [-1, 1]. Jede Oktave ist gedreht, das verdeckt die Achsenausrichtung des Gitters. */
	static double fbm(long seed, double x, double z, int octaves, double persistence) {
		double sum = 0.0;
		double amp = 1.0;
		double norm = 0.0;
		double px = x;
		double pz = z;
		for (int o = 0; o < octaves; o++) {
			sum += amp * value(seed + o * 0x632BE59BD9B4E019L, px, pz);
			norm += amp;
			amp *= persistence;
			double nx = (0.8 * px - 0.6 * pz) * 2.0 + 17.3;
			double nz = (0.6 * px + 0.8 * pz) * 2.0 - 9.1;
			px = nx;
			pz = nz;
		}
		return sum / norm;
	}

	/** Gratiges Rauschen in [0, 1]: Gebirgskaemme. */
	static double ridged(long seed, double x, double z, int octaves) {
		double sum = 0.0;
		double amp = 1.0;
		double norm = 0.0;
		double px = x;
		double pz = z;
		double weight = 1.0;
		for (int o = 0; o < octaves; o++) {
			double v = 1.0 - Math.abs(value(seed + o * 0x632BE59BD9B4E019L, px, pz));
			v *= v;
			v *= weight;
			weight = Math.min(1.0, Math.max(0.0, v * 2.0));
			sum += amp * v;
			norm += amp;
			amp *= 0.5;
			double nx = (0.8 * px - 0.6 * pz) * 2.0 + 17.3;
			double nz = (0.6 * px + 0.8 * pz) * 2.0 - 9.1;
			px = nx;
			pz = nz;
		}
		return sum / norm;
	}

	static double smoothstep(double a, double b, double x) {
		double t = Math.min(1.0, Math.max(0.0, (x - a) / (b - a)));
		return t * t * (3.0 - 2.0 * t);
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}
}
