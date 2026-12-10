package io.github.sirgodless.plannedworld.api.math;

/**
 * Value noise from integer mixing, addition, multiplication and {@code floor} only. In Java this is bit-identical across
 * all platforms (no sin, no cos). Used by the base extension and by the terrain sampler of the core, so that both see the same
 * noise.
 */
public final class ValueNoise {

	private ValueNoise() {
	}

	private static double lattice(long seed, long layer, long ix, long iz) {
		long h = Mix.mix(seed + layer * 0x9E3779B97F4A7C15L);
		h = Mix.mix(h ^ (ix * 0xC2B2AE3D27D4EB4FL));
		h = Mix.mix(h ^ (iz * 0x165667B19E3779F9L));
		return (h >>> 11) * 0x1.0p-53;
	}

	/** Value in [0, 1). */
	public static double value(long seed, long layer, double x, double z) {
		double fx = Math.floor(x);
		double fz = Math.floor(z);
		long ix = (long) fx;
		long iz = (long) fz;
		double tx = Smooth.curve(x - fx);
		double tz = Smooth.curve(z - fz);
		double a = lattice(seed, layer, ix, iz);
		double b = lattice(seed, layer, ix + 1, iz);
		double c = lattice(seed, layer, ix, iz + 1);
		double d = lattice(seed, layer, ix + 1, iz + 1);
		return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
	}

	/** Fractal noise in [0, 1): octaves of {@link #value}, each at twice the frequency and half the weight. */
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
