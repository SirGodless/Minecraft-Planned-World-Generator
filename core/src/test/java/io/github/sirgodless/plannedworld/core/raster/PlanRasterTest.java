package io.github.sirgodless.plannedworld.core.raster;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import io.github.sirgodless.plannedworld.core.terrain.BiomeRules;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import io.github.sirgodless.plannedworld.core.terrain.FieldSource;
import io.github.sirgodless.plannedworld.core.terrain.TerrainSampler;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PlanRasterTest {

	private static final long SEED = 20260101L;
	private static final PlanDocument DOC = PlanDocument.empty(8192, SEED);
	private static TerrainSampler sampler;

	@BeforeAll
	static void bake() {
		PlanResult r = PlanRunner.run(DOC, ExtensionRegistry.of(List.of(new BaseExtension())), 2);
		sampler = new TerrainSampler(FieldSource.of(r.fields()), SEED, DOC.dimensions());
	}

	@Test
	void pixelsAtZoomZeroMatchTheColumns() {
		PlanRaster.Tile t = PlanRaster.render(sampler, DOC.worldSize(), 0, 0, 0);
		for (int z = 0; z < PlanRaster.TILE; z += 7) {
			for (int x = 0; x < PlanRaster.TILE; x += 5) {
				Column c = sampler.column(x, z);
				assertEquals(PlanRaster.surfaceOf(c).ordinal(), t.surface()[z * PlanRaster.TILE + x], x + "," + z);
			}
		}
	}

	@Test
	void pixelsOutsideTheWorldAreUnknown() {
		int level = 5;
		int step = PlanRaster.step(level);
		// The tile that starts at the east edge of the world is empty, the one at the origin is not
		int tx = (int) (DOC.worldSize() / 2 / (PlanRaster.TILE * (long) step));
		PlanRaster.Tile out = PlanRaster.render(sampler, DOC.worldSize(), level, tx, 0);
		for (byte b : out.surface()) {
			assertEquals(PlanRaster.Surface.UNKNOWN.ordinal(), b);
		}
		PlanRaster.Tile in = PlanRaster.render(sampler, DOC.worldSize(), level, -1, -1);
		for (byte b : in.surface()) {
			assertNotEquals(PlanRaster.Surface.UNKNOWN.ordinal(), b);
		}
	}

	@Test
	void aTileOnTheEdgeIsCutAtTheWorldBorder() {
		// Level 6: 64 blocks per pixel, the tile (-1, 0) spans x from -8192 to 0, the world starts at -4096
		PlanRaster.Tile t = PlanRaster.render(sampler, DOC.worldSize(), 6, -1, 0);
		int unknown = 0;
		int known = 0;
		for (int x = 0; x < PlanRaster.TILE; x++) {
			if (t.surface()[x] == PlanRaster.Surface.UNKNOWN.ordinal()) {
				unknown++;
			} else {
				known++;
			}
		}
		assertEquals(64, unknown);
		assertEquals(64, known);
	}

	@Test
	void waterIsDarkerWhenDeeper() {
		// Find two water pixels at different depth and compare their shade
		int shallow = Integer.MAX_VALUE;
		int deep = Integer.MIN_VALUE;
		PlanRaster.Tile t = PlanRaster.render(sampler, DOC.worldSize(), 4, -2, -1);
		int bestShallow = 0;
		int bestDeep = 0;
		for (int p = 0; p < t.shade().length; p++) {
			int s = t.surface()[p];
			if (PlanRaster.Surface.values()[s].water()) {
				if (t.shade()[p] > deep) {
					deep = t.shade()[p];
					bestShallow = p;
				}
				if (t.shade()[p] < shallow) {
					shallow = t.shade()[p];
					bestDeep = p;
				}
			}
		}
		assertTrue(bestShallow != bestDeep, "The tile needs different water depths for this test");
		assertTrue(shallow < deep);
		assertTrue(shallow >= -127 && deep <= 0, "Water shade only darkens: " + shallow + ".." + deep);
	}

	@Test
	void colorsStayInRangeAndShadeChangesThem() {
		for (PlanRaster.Surface s : PlanRaster.Surface.values()) {
			for (int shade = -127; shade <= 127; shade += 127) {
				int c = PlanRaster.rgb(s.ordinal(), shade);
				assertEquals(0, c >>> 24);
			}
			assertNotEquals(PlanRaster.rgb(s.ordinal(), -100), PlanRaster.rgb(s.ordinal(), 100), s.name());
			assertEquals(s.rgb(), PlanRaster.rgb(s.ordinal(), 0));
		}
	}

	@Test
	void everyBiomeOfTheRulesHasASurface() {
		for (String biome : io.github.sirgodless.plannedworld.core.terrain.BiomeRules.ALL) {
			Column c = new Column(80, 0, 5, 4, biome);
			assertNotEquals(PlanRaster.Surface.UNKNOWN, PlanRaster.surfaceOf(c), biome);
		}
		// "Under water" gives a water surface even if the biome is a land biome
		Column wet = new Column(40, 63, 6, 6, "minecraft:plains");
		assertTrue(PlanRaster.surfaceOf(wet).water());
	}

	@Test
	void sameTileTwiceAndInvalidLevels() {
		PlanRaster.Tile a = PlanRaster.render(sampler, DOC.worldSize(), 3, 1, -2);
		PlanRaster.Tile b = PlanRaster.render(sampler, DOC.worldSize(), 3, 1, -2);
		assertArrayEquals(a.surface(), b.surface());
		assertArrayEquals(a.shade(), b.shade());
		assertThrows(IllegalArgumentException.class, () -> PlanRaster.render(sampler, DOC.worldSize(), PlanRaster.MAX_LEVEL + 1, 0, 0));
		assertThrows(IllegalArgumentException.class, () -> new PlanRaster.Tile(new byte[3], new byte[3]));
	}

	@Test
	void referenceTilesStayFixed() throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		for (int level : new int[] {0, 2, 5}) {
			PlanRaster.Tile t = PlanRaster.render(sampler, DOC.worldSize(), level, -1, 0);
			md.update(t.surface());
			md.update(t.shade());
		}
		assertEquals("3103a0694fa13296bd82f32da7c54ab02dd39d25b5d5dbb94e046635290810f9", HexFormat.of().formatHex(md.digest()));
	}

	private static PlanRaster.Surface[] grid(int n, PlanRaster.Surface fill) {
		PlanRaster.Surface[] g = new PlanRaster.Surface[n * n];
		java.util.Arrays.fill(g, fill);
		return g;
	}

	private static boolean[] allInside(int n) {
		boolean[] b = new boolean[n * n];
		java.util.Arrays.fill(b, true);
		return b;
	}

	@Test
	void smoothingRemovesDetachedPatchesButKeepsEdgesAndBigAreas() {
		int n = 40;
		PlanRaster.Surface[] g = grid(n, PlanRaster.Surface.FOREST);
		// A single pixel, a 3 x 3 blob, and a left half of plains with a straight edge
		g[20 * n + 20] = PlanRaster.Surface.DESERT;
		for (int j = 10; j < 13; j++) {
			for (int i = 25; i < 28; i++) {
				g[j * n + i] = PlanRaster.Surface.SAVANNA;
			}
		}
		for (int j = 0; j < n; j++) {
			for (int i = 0; i < 8; i++) {
				g[j * n + i] = PlanRaster.Surface.PLAINS;
			}
		}
		PlanRaster.Surface[] out = PlanRaster.smooth(g, allInside(n), n);
		assertEquals(PlanRaster.Surface.FOREST, out[20 * n + 20], "single pixel gone");
		assertEquals(PlanRaster.Surface.FOREST, out[11 * n + 26], "small blob gone");
		for (int j = 5; j < n - 5; j++) {
			assertEquals(PlanRaster.Surface.PLAINS, out[j * n + 7], "straight edge stays (last plains column)");
			assertEquals(PlanRaster.Surface.FOREST, out[j * n + 8], "straight edge stays (first forest column)");
		}
		// A 7 x 7 area is a real area and stays
		PlanRaster.Surface[] big = grid(n, PlanRaster.Surface.FOREST);
		for (int j = 15; j < 22; j++) {
			for (int i = 15; i < 22; i++) {
				big[j * n + i] = PlanRaster.Surface.DESERT;
			}
		}
		PlanRaster.Surface[] outBig = PlanRaster.smooth(big, allInside(n), n);
		assertEquals(PlanRaster.Surface.DESERT, outBig[18 * n + 18]);
	}

	@Test
	void smoothingNeverExchangesLandAndWaterAndKeepsThinThings() {
		int n = 40;
		PlanRaster.Surface[] g = grid(n, PlanRaster.Surface.OCEAN);
		g[20 * n + 20] = PlanRaster.Surface.FOREST;
		assertEquals(PlanRaster.Surface.FOREST, PlanRaster.smooth(g, allInside(n), n)[20 * n + 20], "an islet stays an islet");
		PlanRaster.Surface[] l = grid(n, PlanRaster.Surface.FOREST);
		l[20 * n + 20] = PlanRaster.Surface.OCEAN;
		assertEquals(PlanRaster.Surface.OCEAN, PlanRaster.smooth(l, allInside(n), n)[20 * n + 20], "a pond stays a pond");
		// Roads and rivers are thin on purpose
		PlanRaster.Surface[] r = grid(n, PlanRaster.Surface.FOREST);
		for (int j = 0; j < n; j++) {
			r[j * n + 20] = PlanRaster.Surface.ROAD;
			r[j * n + 30] = PlanRaster.Surface.RIVER;
		}
		PlanRaster.Surface[] outR = PlanRaster.smooth(r, allInside(n), n);
		assertEquals(PlanRaster.Surface.ROAD, outR[20 * n + 20]);
		assertEquals(PlanRaster.Surface.RIVER, outR[20 * n + 30]);
		// A beach next to water is a shore; one far inland is a patch
		PlanRaster.Surface[] b = grid(n, PlanRaster.Surface.FOREST);
		b[20 * n + 20] = PlanRaster.Surface.BEACH;
		assertEquals(PlanRaster.Surface.FOREST, PlanRaster.smooth(b, allInside(n), n)[20 * n + 20], "inland beach patch gone");
		PlanRaster.Surface[] s = grid(n, PlanRaster.Surface.FOREST);
		s[20 * n + 20] = PlanRaster.Surface.BEACH;
		s[20 * n + 22] = PlanRaster.Surface.OCEAN;
		assertEquals(PlanRaster.Surface.BEACH, PlanRaster.smooth(s, allInside(n), n)[20 * n + 20], "shore beach stays");
	}

	@Test
	void smoothingIgnoresPixelsOutsideTheWorld() {
		int n = 40;
		boolean[] inside = allInside(n);
		PlanRaster.Surface[] g = grid(n, PlanRaster.Surface.FOREST);
		for (int j = 0; j < n; j++) {
			for (int i = 0; i < 12; i++) {
				inside[j * n + i] = false;
				g[j * n + i] = null;
			}
		}
		PlanRaster.Surface[] out = PlanRaster.smooth(g, inside, n);
		assertEquals(null, out[20 * n + 5]);
		assertEquals(PlanRaster.Surface.FOREST, out[20 * n + 13]);
	}
}
