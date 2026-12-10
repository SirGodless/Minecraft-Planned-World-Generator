package io.github.sirgodless.plannedworld.base.continent;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.base.grid.MaskOutline;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests of the growing blobs and of the outlines (milestone 8b). */
public class ContinentLayoutTest {

	static final int N = ContinentGenerator.GRID;
	static final long SIZE = 16384;

	/** SplitMix64, as the core uses it. */
	public static Rng rng(long seed) {
		return new Rng() {
			long state = seed;

			@Override
			public long nextLong() {
				long z = (state += 0x9E3779B97F4A7C15L);
				z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
				z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
				return z ^ (z >>> 31);
			}

			@Override
			public double nextDouble() {
				return (nextLong() >>> 11) * 0x1.0p-53;
			}

			@Override
			public int nextInt(int bound) {
				return (int) (nextDouble() * bound);
			}
		};
	}

	static ContinentLayout.Result layout(long seed, long size) {
		return ContinentLayout.generate(N, rng(seed), ContinentLayout.Params.defaults(size));
	}

	@Test
	void theNumberOfBlobsGrowsWithTheWorldSize() {
		assertEquals(4, ContinentLayout.Params.defaults(4096).blobs());
		assertEquals(16, ContinentLayout.Params.defaults(16384).blobs());
		assertEquals(64, ContinentLayout.Params.defaults(65536).blobs());
		assertEquals(250, ContinentLayout.Params.defaults(1_000_000).blobs());
		assertEquals(4, ContinentLayout.Params.defaults(512).blobs());
		assertThrows(IllegalArgumentException.class, () -> new ContinentLayout.Params(3, 0.45, 0.7, 0.06, 1, 0.3));
		assertThrows(IllegalArgumentException.class, () -> new ContinentLayout.Params(251, 0.45, 0.7, 0.06, 1, 0.3));
	}

	@Test
	void sameSeedGivesTheSameMaskAndAnotherSeedAnotherOne() {
		ContinentLayout.Result a = layout(1, SIZE);
		ContinentLayout.Result b = layout(1, SIZE);
		ContinentLayout.Result c = layout(2, SIZE);
		assertArrayEquals(a.land(), b.land());
		assertEquals(a.noiseSeed(), b.noiseSeed());
		assertFalse(java.util.Arrays.equals(a.land(), c.land()));
	}

	@Test
	void landNeverTouchesTheBorderAndTheMinimumShareIsReached() {
		int clear = 2;
		for (long seed = 1; seed <= 24; seed++) {
			ContinentLayout.Result r = layout(seed, SIZE);
			assertTrue(r.reached(), "seed " + seed + " share " + r.share());
			assertTrue(r.share() >= 0.30, "seed " + seed + " share " + r.share());
			for (int z = 0; z < N; z++) {
				for (int x = 0; x < N; x++) {
					int d = Math.min(Math.min(x, z), Math.min(N - 1 - x, N - 1 - z));
					if (d < clear) {
						assertEquals(0, r.land()[z * N + x], "seed " + seed + " cell " + x + "," + z);
					}
				}
			}
		}
	}

	@Test
	void withoutAMinimumTheShareIsWhateverGrows() {
		ContinentLayout.Params p = new ContinentLayout.Params(16, 0.45, 0.7, 0.06, 1, 0);
		ContinentLayout.Result r = ContinentLayout.generate(N, rng(5), p);
		assertEquals(1, r.factor(), 0);
		assertTrue(r.reached());
	}

	@Test
	void anUnreachableMinimumGivesTheBestResultAndSaysSo() {
		ContinentLayout.Params p = new ContinentLayout.Params(16, 0.45, 0.7, 0.06, 1, 0.95);
		ContinentLayout.Result r = ContinentLayout.generate(N, rng(5), p);
		assertFalse(r.reached());
		assertEquals(8, r.factor(), 0);
		assertTrue(r.share() < 0.95);
	}

	@Test
	void outlinesAreValidRingsInsideTheWorldThatMatchTheMask() {
		double cell = (double) SIZE / N;
		double half = SIZE / 2.0;
		for (long seed = 1; seed <= 12; seed++) {
			ContinentLayout.Result r = layout(seed, SIZE);
			List<MaskOutline.Ring> raw = ContinentGenerator.trace(r, SIZE);
			assertFalse(raw.isEmpty(), "seed " + seed);
			double area = 0;
			for (MaskOutline.Ring ring : raw) {
				MaskOutline.Ring fin = MaskOutline.validRing(ring, cell, r.noiseSeed(), ContinentGenerator.LADDER);
				assertNotNull(fin, "seed " + seed + ": a ring without a valid outline");
				assertTrue(fin.size() >= 3 && fin.size() <= ring.size(), "seed " + seed + " vertices " + fin.size() + " of " + ring.size());
				List<Geometry.PointGeom> pts = new ArrayList<>();
				for (int i = 0; i < fin.size(); i++) {
					assertTrue(Math.abs(fin.x()[i]) < half && Math.abs(fin.z()[i]) < half, "inside the world");
					pts.add(new Geometry.PointGeom(fin.x()[i], fin.z()[i]));
				}
				assertFalse(GeometryMath.selfIntersects(new Geometry.Polygon(pts)), "seed " + seed);
				area += fin.area();
			}
			double expected = r.share() * SIZE * (double) SIZE;
			assertEquals(expected, area, expected * 0.10, "seed " + seed + ": area of the polygons against the mask");
		}
	}

	@Test
	void theFirstVertexIsTheOneWithTheSmallestZ() {
		ContinentLayout.Result r = layout(3, SIZE);
		double cell = (double) SIZE / N;
		for (MaskOutline.Ring ring : ContinentGenerator.trace(r, SIZE)) {
			MaskOutline.Ring fin = MaskOutline.validRing(ring, cell, r.noiseSeed(), ContinentGenerator.LADDER);
			for (int i = 1; i < fin.size(); i++) {
				assertTrue(fin.z()[i] >= fin.z()[0], "z");
			}
		}
	}

	@Test
	void detailKeepsTheOutlineNearTheContour() {
		ContinentLayout.Result r = layout(4, SIZE);
		double cell = (double) SIZE / N;
		MaskOutline.Ring biggest = null;
		for (MaskOutline.Ring ring : ContinentGenerator.trace(r, SIZE)) {
			if (biggest == null || ring.area() > biggest.area()) {
				biggest = ring;
			}
		}
		MaskOutline.Ring fin = MaskOutline.finish(biggest, cell, r.noiseSeed(), 0.35, 0.2);
		// every raw contour point lies within 0.35 cells of displacement plus 0.2 cells of simplification, plus rounding
		double worst = 0;
		for (int i = 0; i < biggest.size(); i++) {
			double best = Double.MAX_VALUE;
			for (int k = 0, j = fin.size() - 1; k < fin.size(); j = k++) {
				best = Math.min(best, segmentDistance(biggest.x()[i], biggest.z()[i], fin.x()[j], fin.z()[j], fin.x()[k], fin.z()[k]));
			}
			worst = Math.max(worst, best);
		}
		assertTrue(worst <= 0.65 * cell, "worst deviation " + worst / cell + " cells");
	}

	private static double segmentDistance(double px, double pz, double ax, double az, double bx, double bz) {
		double dx = bx - ax;
		double dz = bz - az;
		double len2 = dx * dx + dz * dz;
		double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / len2));
		return Math.hypot(px - (ax + t * dx), pz - (az + t * dz));
	}

	@Test
	void aRunIsFastEnough() {
		long t = System.nanoTime();
		layout(7, SIZE);
		double seconds = (System.nanoTime() - t) / 1e9;
		assertTrue(seconds < 20, "layout took " + seconds + " s");
	}
}
