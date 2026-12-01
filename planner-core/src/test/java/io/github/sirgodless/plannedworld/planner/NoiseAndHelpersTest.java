package io.github.sirgodless.plannedworld.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NoiseAndHelpersTest {

	@Test
	void noiseIsDeterministicAndInRange() {
		double min = 1e9;
		double max = -1e9;
		for (int i = 0; i < 20000; i++) {
			double x = (i * 0.37) % 53.0 - 10.0;
			double z = (i * 0.91) % 47.0 - 20.0;
			double v = Noise.value(42L, x, z);
			assertEquals(v, Noise.value(42L, x, z));
			min = Math.min(min, v);
			max = Math.max(max, v);
			double f = Noise.fbm(7L, x, z, 5, 0.5);
			assertTrue(f >= -1.01 && f <= 1.01, "fbm ausserhalb: " + f);
			double r = Noise.ridged(9L, x, z, 5);
			assertTrue(r >= -1e-9 && r <= 1.0 + 1e-9, "ridged ausserhalb: " + r);
		}
		assertTrue(min < -0.5 && max > 0.5, "Das Rauschen nutzt seinen Bereich nicht: " + min + " .. " + max);
	}

	@Test
	void differentSeedsGiveDifferentNoise() {
		int different = 0;
		for (int i = 0; i < 100; i++) {
			if (Noise.value(1L, i * 0.7, i * 0.3) != Noise.value(2L, i * 0.7, i * 0.3)) {
				different++;
			}
		}
		assertTrue(different > 90);
	}

	@Test
	void heapPopsInAscendingOrderWithIndexTieBreak() {
		LongHeap heap = new LongHeap(4);
		float[] values = {5f, 1f, 3f, 1f, 9f, 2f, 3f};
		for (int i = 0; i < values.length; i++) {
			heap.push(LongHeap.key(values[i], i));
		}
		int[] expected = {1, 3, 5, 2, 6, 0, 4};
		for (int e : expected) {
			assertEquals(e, LongHeap.index(heap.pop()));
		}
		assertTrue(heap.isEmpty());
	}

	@Test
	void distanceTransformMeasuresDistanceToNearestSource() {
		int n = 9;
		boolean[] src = new boolean[n * n];
		src[4 * n + 4] = true;
		float[] d = Distance.transform(src, n);
		assertEquals(0f, d[4 * n + 4]);
		assertEquals(1f, d[4 * n + 5], 1e-6f);
		assertEquals(4f, d[4 * n + 8], 1e-6f);
		assertEquals(1.4142135f, d[5 * n + 5], 1e-5f);
	}

	@Test
	void biomeTablePicksTheRuleWithTheHighestPriority() {
		BiomeTable t = new BiomeTable(List.of(
				new BiomeTable.Rule("test:low", 0, 1, 0, 1, -1000, 1000, 1),
				new BiomeTable.Rule("test:high", 0, 1, 0, 1, 0, 1000, 5),
				new BiomeTable.Rule("minecraft:plains", 0, 1, 0, 1, -1000, 1000, 0)));
		assertEquals("test:high", t.ids().get(t.classify(0.5, 0.5, 10)));
		assertEquals("test:low", t.ids().get(t.classify(0.5, 0.5, -10)));
	}

	@Test
	void defaultBiomeTableCoversTheClimateSpace() {
		BiomeTable t = BiomeTable.defaults();
		for (double temp = 0; temp <= 1.0; temp += 0.05) {
			for (double m = 0; m <= 1.0; m += 0.05) {
				for (double e : new double[] {-40, -5, 0.5, 2, 10, 40, 80, 120}) {
					int idx = t.classify(temp, m, e);
					assertTrue(idx >= 0 && idx < t.ids().size());
				}
			}
		}
		assertEquals("minecraft:desert", t.ids().get(t.classify(0.9, 0.1, 10)));
		assertEquals("minecraft:snowy_plains", t.ids().get(t.classify(0.1, 0.2, 10)));
	}
}
