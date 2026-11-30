package io.github.sirgodless.plannedworld.planner.bench;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.util.stream.IntStream;

/**
 * SPIKE 5: Misst Zeit und Speicher von Stellvertreter-Lasten fuer das Backen (Stufe B) auf einem N x N Raster.
 *
 * <p>Das ist NICHT das echte Backen (das entsteht in Phase 2), sondern Arbeit derselben Art:
 * <ol>
 *   <li>Rauschen fuer die Hoehe (4 Oktaven, parallel)</li>
 *   <li>Hoehen sortieren (Zaehlsortierung auf 16 Bit)</li>
 *   <li>Abflussrichtung nach steilstem Abstieg (D8, parallel)</li>
 *   <li>Abflussmenge entlang der Sortierung, von oben nach unten (sequentiell)</li>
 *   <li>Glaettung als Ersatz fuer Gelaendeformung (zwei Durchlaeufe, parallel)</li>
 * </ol>
 * Senken werden nicht gefuellt. Das echte Backen hat zusaetzlich Vektoren (Fluesse, Strassen), Pfadsuche und Kachel-Ein- und -Ausgabe.
 *
 * <p>Aufruf: {@code java -Xmx4g -cp ... BakeBenchmark 8192}
 */
public final class BakeBenchmark {

	private BakeBenchmark() {
	}

	public static void main(String[] args) {
		int n = Integer.parseInt(args[0]);
		long cells = (long) n * n;
		if (cells > Integer.MAX_VALUE - 8) {
			throw new IllegalArgumentException("Mehr Zellen als ein Java-Array fasst, hier braucht es Kacheln: " + cells);
		}
		int size = (int) cells;
		Runtime rt = Runtime.getRuntime();
		System.out.printf("N=%d (%,d Zellen), Max-Heap %,d MB, Kerne %d%n", n, cells, rt.maxMemory() >> 20, rt.availableProcessors());

		long t = System.nanoTime();
		float[] h = new float[size];
		fillNoise(h, n);
		t = lap("1 Rauschen (Hoehe)", t, rt);

		short[] key = new short[size];
		int[] counts = new int[65537];
		for (int i = 0; i < size; i++) {
			int k = (int) (h[i] * 65535f);
			key[i] = (short) k;
			counts[(k & 0xFFFF) + 1]++;
		}
		for (int i = 0; i < 65536; i++) {
			counts[i + 1] += counts[i];
		}
		int[] order = new int[size];
		// aufsteigend sortiert, bei der Abflussmenge wird rueckwaerts (hoechste Zellen zuerst) durchgegangen
		for (int i = 0; i < size; i++) {
			order[counts[key[i] & 0xFFFF]++] = i;
		}
		key = null;
		t = lap("2 Sortieren nach Hoehe", t, rt);

		byte[] dir = new byte[size];
		fillDirections(h, dir, n);
		t = lap("3 Abflussrichtung (D8)", t, rt);

		int[] acc = new int[size];
		for (int i = 0; i < size; i++) {
			acc[i] = 1;
		}
		int[] dx = {1, 1, 0, -1, -1, -1, 0, 1};
		int[] dz = {0, 1, 1, 1, 0, -1, -1, -1};
		for (int i = size - 1; i >= 0; i--) {
			int c = order[i];
			int d = dir[c];
			if (d >= 0) {
				int x = c % n + dx[d];
				int z = c / n + dz[d];
				acc[z * n + x] += acc[c];
			}
		}
		t = lap("4 Abflussmenge", t, rt);
		order = null;
		dir = null;

		float[] tmp = new float[size];
		blurRows(h, tmp, n, 8);
		blurCols(tmp, h, n, 8);
		t = lap("5 Glaettung (Formung)", t, rt);

		long maxAcc = 0;
		for (int i = 0; i < size; i++) {
			maxAcc = Math.max(maxAcc, acc[i]);
		}
		long peakHeap = 0;
		for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
			if (pool.getType() == MemoryType.HEAP) {
				peakHeap += pool.getPeakUsage().getUsed();
			}
		}
		System.out.printf("Pruefsumme: Hoehe[%d]=%.3f, groesste Abflussmenge %d%n", size / 2, h[size / 2], maxAcc);
		System.out.printf("Spitzenwert Heap (Summe der Pool-Spitzen, obere Schranke): %,d MB%n", peakHeap >> 20);
	}

	private static void fillNoise(float[] h, int n) {
		IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				h[z * n + x] = fbm(x, z, n);
			}
		});
	}

	private static void fillDirections(float[] h, byte[] dir, int n) {
		IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				dir[z * n + x] = steepestDescent(h, n, x, z);
			}
		});
	}

	private static long lap(String label, long since, Runtime rt) {
		long now = System.nanoTime();
		long used = rt.totalMemory() - rt.freeMemory();
		System.out.printf("  %-28s %8d ms   Heap belegt %,6d MB%n", label, (now - since) / 1_000_000, used >> 20);
		return System.nanoTime();
	}

	private static byte steepestDescent(float[] h, int n, int x, int z) {
		float here = h[z * n + x];
		float best = 0f;
		byte bestDir = -1;
		int[] dx = {1, 1, 0, -1, -1, -1, 0, 1};
		int[] dz = {0, 1, 1, 1, 0, -1, -1, -1};
		for (int d = 0; d < 8; d++) {
			int nx = x + dx[d];
			int nz = z + dz[d];
			if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
				continue;
			}
			float drop = (here - h[nz * n + nx]) / (d % 2 == 0 ? 1f : 1.4142135f);
			if (drop > best) {
				best = drop;
				bestDir = (byte) d;
			}
		}
		return bestDir;
	}

	private static void blurRows(float[] src, float[] dst, int n, int r) {
		IntStream.range(0, n).parallel().forEach(z -> {
			int row = z * n;
			float sum = 0f;
			for (int x = -r; x <= r; x++) {
				sum += src[row + Math.min(Math.max(x, 0), n - 1)];
			}
			float w = 2 * r + 1;
			for (int x = 0; x < n; x++) {
				dst[row + x] = sum / w;
				sum += src[row + Math.min(x + r + 1, n - 1)] - src[row + Math.max(x - r, 0)];
			}
		});
	}

	private static void blurCols(float[] src, float[] dst, int n, int r) {
		IntStream.range(0, n).parallel().forEach(x -> {
			float sum = 0f;
			for (int z = -r; z <= r; z++) {
				sum += src[Math.min(Math.max(z, 0), n - 1) * n + x];
			}
			float w = 2 * r + 1;
			for (int z = 0; z < n; z++) {
				dst[z * n + x] = sum / w;
				sum += src[Math.min(z + r + 1, n - 1) * n + x] - src[Math.max(z - r, 0) * n + x];
			}
		});
	}

	/** Vier Oktaven Value-Noise ueber das ganze Raster, Ergebnis in [0, 1). */
	private static float fbm(int x, int z, int n) {
		float v = 0f;
		float amp = 1f;
		float norm = 0f;
		double scale = 8.0 / n;
		for (int o = 0; o < 4; o++) {
			v += amp * valueNoise(x * scale * (1 << o), z * scale * (1 << o), o);
			norm += amp;
			amp *= 0.5f;
		}
		return v / norm;
	}

	private static float valueNoise(double x, double z, int seed) {
		int x0 = (int) Math.floor(x);
		int z0 = (int) Math.floor(z);
		float tx = (float) (x - x0);
		float tz = (float) (z - z0);
		tx = tx * tx * (3f - 2f * tx);
		tz = tz * tz * (3f - 2f * tz);
		float a = lattice(seed, x0, z0);
		float b = lattice(seed, x0 + 1, z0);
		float c = lattice(seed, x0, z0 + 1);
		float d = lattice(seed, x0 + 1, z0 + 1);
		float top = a + (b - a) * tx;
		float bottom = c + (d - c) * tx;
		return top + (bottom - top) * tz;
	}

	private static float lattice(long seed, int x, int z) {
		long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L;
		h ^= h >>> 32;
		h *= 0xD6E8FEB86659FD93L;
		h ^= h >>> 32;
		return (h >>> 40) / (float) (1L << 24);
	}
}
