package io.github.sirgodless.plannedworld.core.raster;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.PlanResult;
import io.github.sirgodless.plannedworld.core.PlanRunner;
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
		PlanRaster.Tile t = PlanRaster.render(sampler, DOC.worldSize(), 2, -4, -4);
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
		assertEquals("1d25daae57f8271d9d98bca4e569fcb7678b372631805b30d29094c2f98546fd", HexFormat.of().formatHex(md.digest()));
	}
}
