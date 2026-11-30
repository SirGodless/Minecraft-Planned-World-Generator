package io.github.sirgodless.plannedworld.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class HeightRasterTest {

	/** 2 x 2 Zellen zu je 4 Bloecken, Ursprung (0,0). Zellmitten liegen bei Block 1.5 und 5.5. */
	private static HeightRaster twoByTwo() {
		return new HeightRaster(2, 2, 4, 0, 0, new float[] {10f, 20f, 30f, 40f});
	}

	@Test
	void valueAtCellCenterIsCellValue() {
		// Bei 1 Block pro Zelle ist jeder Block eine Zellmitte, die Abfrage muss den Zellwert liefern.
		HeightRaster r = new HeightRaster(2, 2, 1, 0, 0, new float[] {10f, 20f, 30f, 40f});
		assertEquals(10f, r.sample(0, 0), 1e-6f);
		assertEquals(20f, r.sample(1, 0), 1e-6f);
		assertEquals(30f, r.sample(0, 1), 1e-6f);
		assertEquals(40f, r.sample(1, 1), 1e-6f);
	}

	@Test
	void interpolatesBilinearlyBetweenCellCenters() {
		HeightRaster r = twoByTwo();
		// Zwischen den Zellmitten x=1.5 (10) und x=5.5 (20) steigt der Wert linear um 2.5 je Block.
		float a = r.sample(2, 1);
		float b = r.sample(3, 1);
		float c = r.sample(4, 1);
		assertEquals(2.5f, b - a, 1e-4f);
		assertEquals(2.5f, c - b, 1e-4f);
	}

	@Test
	void clampsToEdgeOutsideRaster() {
		HeightRaster r = twoByTwo();
		assertEquals(r.sample(0, 0), r.sample(-1000, -1000), 1e-6f);
		assertEquals(40f, r.sample(100000, 100000), 1e-6f);
	}

	@Test
	void minAndMaxBoundAllSamples() {
		HeightRaster r = SpikeHeightMaps.valueNoise(7L, 64, 8, 100f, 40f);
		for (int x = -400; x < 400; x += 7) {
			for (int z = -400; z < 400; z += 7) {
				float h = r.sample(x, z);
				assertTrue(h >= r.minValue() - 1e-3f && h <= r.maxValue() + 1e-3f, "Wert ausserhalb der Schranken: " + h);
			}
		}
	}

	@Test
	void rejectsWrongDataLength() {
		assertThrows(IllegalArgumentException.class, () -> new HeightRaster(2, 2, 4, 0, 0, new float[3]));
	}

	@Test
	void constructorCopiesData() {
		float[] data = {1f, 2f, 3f, 4f};
		HeightRaster r = new HeightRaster(2, 2, 1, 0, 0, data);
		data[0] = 999f;
		assertEquals(1f, r.cell(0, 0));
	}

	@Test
	void sameSeedGivesIdenticalRaster() {
		assertEquals(SpikeHeightMaps.valueNoise(42L, 64, 8, 100f, 40f), SpikeHeightMaps.valueNoise(42L, 64, 8, 100f, 40f));
	}

	@Test
	void differentSeedGivesDifferentRaster() {
		assertNotEquals(SpikeHeightMaps.valueNoise(1L, 64, 8, 100f, 40f), SpikeHeightMaps.valueNoise(2L, 64, 8, 100f, 40f));
	}

	@Test
	void queryOrderAndThreadsDoNotChangeResults() throws Exception {
		HeightRaster r = SpikeHeightMaps.valueNoise(99L, 128, 8, 90f, 30f);
		int n = 2000;
		int[][] points = new int[n][2];
		for (int i = 0; i < n; i++) {
			points[i][0] = (i * 7919) % 900 - 450;
			points[i][1] = (i * 104729) % 900 - 450;
		}
		float[] expected = new float[n];
		for (int i = 0; i < n; i++) {
			expected[i] = r.sample(points[i][0], points[i][1]);
		}
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			order.add(i);
		}
		Collections.shuffle(order, new java.util.Random(5));
		ExecutorService pool = Executors.newFixedThreadPool(8);
		try {
			List<Future<float[]>> futures = new ArrayList<>();
			for (int t = 0; t < 8; t++) {
				final int offset = t;
				futures.add(pool.submit(() -> {
					float[] out = new float[n];
					for (int k = offset; k < n; k += 8) {
						int i = order.get(k);
						out[i] = r.sample(points[i][0], points[i][1]);
					}
					return out;
				}));
			}
			for (Future<float[]> f : futures) {
				float[] out = f.get();
				for (int i = 0; i < n; i++) {
					if (out[i] != 0f) {
						assertEquals(expected[i], out[i], 0f, "Abweichung an Index " + i);
					}
				}
			}
		} finally {
			pool.shutdown();
		}
	}
}
