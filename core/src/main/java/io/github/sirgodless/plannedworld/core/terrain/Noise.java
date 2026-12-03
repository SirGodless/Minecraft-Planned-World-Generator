package io.github.sirgodless.plannedworld.core.terrain;

/**
 * Wertrauschen fuer das Feindetail. Nur Ganzzahlmischung, Addition, Multiplikation und {@code floor},
 * damit das Ergebnis auf jeder Plattform bitgleich ist.
 */
public final class Noise {

	private Noise() {
	}

	private static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	private static double lattice(long seed, long layer, long ix, long iz) {
		long h = mix(seed + layer * 0x9E3779B97F4A7C15L);
		h = mix(h ^ (ix * 0xC2B2AE3D27D4EB4FL));
		h = mix(h ^ (iz * 0x165667B19E3779F9L));
		return (h >>> 11) * 0x1.0p-53;
	}

	/** Wert in [0, 1). */
	public static double value(long seed, long layer, double x, double z) {
		double fx = Math.floor(x);
		double fz = Math.floor(z);
		long ix = (long) fx;
		long iz = (long) fz;
		double tx = x - fx;
		double tz = z - fz;
		tx = tx * tx * (3 - 2 * tx);
		tz = tz * tz * (3 - 2 * tz);
		double a = lattice(seed, layer, ix, iz);
		double b = lattice(seed, layer, ix + 1, iz);
		double c = lattice(seed, layer, ix, iz + 1);
		double d = lattice(seed, layer, ix + 1, iz + 1);
		return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
	}

	/** Fraktales Rauschen in [0, 1). */
	public static double fbm(long seed, long layer, double x, double z, int octaves) {
		double sum = 0;
		double amp = 1;
		double norm = 0;
		double fx = x;
		double fz = z;
		for (int o = 0; o < octaves; o++) {
			sum += amp * value(seed, layer * 16 + o, fx, fz);
			norm += amp;
			amp *= 0.5;
			fx *= 2;
			fz *= 2;
		}
		return sum / norm;
	}
}
