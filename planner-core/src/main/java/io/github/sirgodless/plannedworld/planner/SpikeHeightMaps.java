package io.github.sirgodless.plannedworld.planner;

/**
 * Erzeugt eine deterministische Testhoehenkarte fuer die Spikes (Value-Noise ohne {@code java.util.Random},
 * damit das Ergebnis weder von Reihenfolge noch von Threads abhaengt).
 *
 * <p>Nur fuer Spikes. Der echte Planer (Phase 1) ersetzt das.
 */
public final class SpikeHeightMaps {

	private SpikeHeightMaps() {
	}

	/**
	 * Quadratische Karte um den Ursprung.
	 *
	 * @param seed          Seed
	 * @param cells         Zellen pro Seite
	 * @param blocksPerCell Bloecke pro Zelle
	 * @param base          mittlere Hoehe in Bloecken
	 * @param amplitude     Schwankung nach oben und unten in Bloecken
	 */
	public static HeightRaster valueNoise(long seed, int cells, int blocksPerCell, float base, float amplitude) {
		return valueNoise(seed, cells, blocksPerCell, base, amplitude, 16);
	}

	/**
	 * Wie oben, mit einstellbarer Merkmalsgroesse.
	 *
	 * @param latticeCells Zellen zwischen zwei Gitterpunkten der groebsten Oktave. Kleiner = kleinteiligeres Gelaende.
	 */
	public static HeightRaster valueNoise(long seed, int cells, int blocksPerCell, float base, float amplitude, int latticeCells) {
		if (latticeCells < 1) {
			throw new IllegalArgumentException("latticeCells muss mindestens 1 sein");
		}
		float[] data = new float[Math.multiplyExact(cells, cells)];
		int half = cells / 2;
		for (int z = 0; z < cells; z++) {
			for (int x = 0; x < cells; x++) {
				float n = 0f;
				float amp = 1f;
				float norm = 0f;
				int freq = 1;
				for (int octave = 0; octave < 4; octave++) {
					n += amp * smoothNoise(seed + octave, (x - half) / (double) latticeCells * freq, (z - half) / (double) latticeCells * freq);
					norm += amp;
					amp *= 0.5f;
					freq *= 2;
				}
				data[z * cells + x] = base + amplitude * (n / norm * 2f - 1f);
			}
		}
		return new HeightRaster(cells, cells, blocksPerCell, -half * blocksPerCell, -half * blocksPerCell, data);
	}

	private static float smoothNoise(long seed, double x, double z) {
		int x0 = (int) Math.floor(x);
		int z0 = (int) Math.floor(z);
		float tx = smooth((float) (x - x0));
		float tz = smooth((float) (z - z0));
		float a = lattice(seed, x0, z0);
		float b = lattice(seed, x0 + 1, z0);
		float c = lattice(seed, x0, z0 + 1);
		float d = lattice(seed, x0 + 1, z0 + 1);
		float top = a + (b - a) * tx;
		float bottom = c + (d - c) * tx;
		return top + (bottom - top) * tz;
	}

	private static float smooth(float t) {
		return t * t * (3f - 2f * t);
	}

	/** Gitterwert in [0, 1) aus einem Integer-Hash, rein funktional. */
	private static float lattice(long seed, int x, int z) {
		long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L;
		h ^= h >>> 32;
		h *= 0xD6E8FEB86659FD93L;
		h ^= h >>> 32;
		h *= 0xD6E8FEB86659FD93L;
		h ^= h >>> 32;
		return (h >>> 40) / (float) (1L << 24);
	}
}
