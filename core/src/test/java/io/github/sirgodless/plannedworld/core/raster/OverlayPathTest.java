package io.github.sirgodless.plannedworld.core.raster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.core.raster.MapFeature.ShapeKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class OverlayPathTest {

	private static int samples(List<double[]> runs) {
		return runs.stream().mapToInt(r -> r.length / 2).sum();
	}

	@Test
	void aLineIsSplitEvenlyAndKeepsItsEnds() {
		List<double[]> runs = OverlayPath.sample(new float[] {0, 0, 100, 0}, false, 8, 50, 0, 1000, 10_000);
		assertEquals(1, runs.size());
		double[] r = runs.get(0);
		// 100 / 8 = 12.5, so 13 parts and 14 samples
		assertEquals(14, r.length / 2);
		assertEquals(0, r[0], 1e-9);
		assertEquals(100, r[r.length - 2], 1e-9);
		for (int i = 2; i < r.length; i += 2) {
			assertEquals(100.0 / 13, r[i] - r[i - 2], 1e-9, "even steps");
		}
	}

	@Test
	void aClosedRingReturnsToItsStart() {
		float[] ring = OverlayPath.rectangle(0, 0, 16, 16);
		List<double[]> runs = OverlayPath.sample(ring, true, 8, 8, 8, 1000, 10_000);
		assertEquals(1, runs.size());
		double[] r = runs.get(0);
		assertEquals(4 * 2 + 1, r.length / 2, "four sides in two parts each, and the closing sample");
		assertEquals(r[0], r[r.length - 2], 1e-9);
		assertEquals(r[1], r[r.length - 1], 1e-9);
	}

	@Test
	void onlySamplesNearTheViewerSurvive() {
		// A long line from 0 to 1000; the viewer is at 500 and sees 40 blocks around
		List<double[]> runs = OverlayPath.sample(new float[] {0, 0, 1000, 0}, false, 10, 500, 0, 40, 10_000);
		assertEquals(1, runs.size());
		double[] r = runs.get(0);
		assertEquals(9, r.length / 2);
		assertEquals(460, r[0], 1e-9);
		assertEquals(540, r[r.length - 2], 1e-9);
	}

	@Test
	void aPathLeavingAndReturningBecomesTwoRuns() {
		// U shaped path: the viewer sees both legs but not the far bottom
		float[] u = {0, 0, 0, 100, 100, 100, 100, 0};
		List<double[]> runs = OverlayPath.sample(u, false, 10, 50, 0, 60, 10_000);
		assertEquals(2, runs.size(), () -> "runs: " + runs.size());
		for (double[] run : runs) {
			for (int i = 0; i < run.length; i += 2) {
				assertTrue(Math.hypot(run[i] - 50, run[i + 1]) <= 60 + 1e-9);
			}
		}
	}

	@Test
	void theSampleLimitStopsTheWork() {
		List<double[]> runs = OverlayPath.sample(new float[] {0, 0, 100000, 0}, false, 1, 50000, 0, 1e9, 500);
		assertEquals(500, samples(runs));
	}

	@Test
	void aSinglePointIsOneSampleAndFarOnesAreNone() {
		assertEquals(1, samples(OverlayPath.sample(new float[] {10, 10}, false, 8, 0, 0, 50, 100)));
		assertEquals(0, samples(OverlayPath.sample(new float[] {10, 10}, false, 8, 500, 0, 50, 100)));
		assertEquals(0, samples(OverlayPath.sample(new float[0], false, 8, 0, 0, 50, 100)));
		assertThrows(IllegalArgumentException.class, () -> OverlayPath.sample(new float[] {0, 0}, false, 0, 0, 0, 10, 10));
	}

	@Test
	void aCircleHasTheRightRadius() {
		float[] c = OverlayPath.circle(100, -50, 20, 32);
		assertEquals(64, c.length);
		for (int i = 0; i < c.length; i += 2) {
			assertEquals(20, Math.hypot(c[i] - 100, c[i + 1] + 50), 1e-3);
		}
		assertThrows(IllegalArgumentException.class, () -> OverlayPath.circle(0, 0, 5, 2));
	}

	@Test
	void distanceToBoundsAndNearness() {
		MapFeature f = new MapFeature("a", "t:t", "", MapFeature.Status.ACTIVE, false, false, 1, 0, 0, 10, 10, ShapeKind.POINT,
				new float[] {5, 5}, new MapFeature.MapPlot(12, 5, 4, "market"), List.of());
		assertEquals(0, OverlayPath.distanceToBounds(f, 5, 5), 1e-9);
		assertEquals(10, OverlayPath.distanceToBounds(f, 20, 5), 1e-9);
		assertEquals(5, OverlayPath.distanceToBounds(f, 13, 14), 1e-9);
		assertTrue(OverlayPath.near(f, 20, 5, 7), "the plot circle reaches a radius beyond the bounds");
		assertFalse(OverlayPath.near(f, 20, 5, 5));
	}
}
