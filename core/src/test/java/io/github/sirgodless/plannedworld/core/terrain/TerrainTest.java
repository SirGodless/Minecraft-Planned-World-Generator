package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.Blocks;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.StandardFields;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.PlanResult;
import io.github.sirgodless.plannedworld.core.PlanRunner;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TerrainTest {

	private static final long SEED = 20260101L;
	private static final PlanDocument DOC = PlanDocument.empty(8192, SEED);
	private static TerrainSampler sampler;
	private static TerrainBuilder builder;

	@BeforeAll
	static void bake() {
		PlanResult r = PlanRunner.run(DOC, ExtensionRegistry.of(List.of(new BaseExtension())), 2);
		FieldSource src = FieldSource.of(r.fields());
		sampler = new TerrainSampler(src, SEED, DOC.dimensions());
		builder = new TerrainBuilder(sampler, DOC.dimensions());
	}

	/** Sammelt eine Box in ein Array [x][z][y] als Palettennummern. */
	private static int[][][] collect(int x0, int z0, int x1, int z1, int y0, int y1, int[][][] into, int ox, int oz, int oy) {
		ColumnSink sink = (x, z, a, b, block) -> {
			for (int y = a; y < b; y++) {
				assertEquals(-1, into[x - ox][z - oz][y - oy], "Block doppelt gesetzt bei " + x + "," + y + "," + z);
				into[x - ox][z - oz][y - oy] = block;
			}
		};
		builder.build(x0, z0, x1, z1, y0, y1, sink);
		return into;
	}

	private static int[][][] empty(int w, int d, int h) {
		int[][][] a = new int[w][d][h];
		for (int[][] p : a) {
			for (int[] q : p) {
				java.util.Arrays.fill(q, -1);
			}
		}
		return a;
	}

	@Test
	void boxDecompositionGivesTheSameBlocks() {
		int x0 = -37;
		int z0 = 1001;
		int w = 70;
		int d = 53;
		int y0 = -64;
		int y1 = 320;
		int[][][] whole = collect(x0, z0, x0 + w, z0 + d, y0, y1, empty(w, d, y1 - y0), x0, z0, y0);

		// Zufaellige Zerlegung in Boxen aus x-, z- und y-Schnitten
		Random rnd = new Random(99);
		for (int round = 0; round < 5; round++) {
			int[][][] parts = empty(w, d, y1 - y0);
			int[] xs = cuts(rnd, x0, x0 + w);
			int[] zs = cuts(rnd, z0, z0 + d);
			int[] ys = cuts(rnd, y0, y1);
			for (int i = 0; i + 1 < xs.length; i++) {
				for (int j = 0; j + 1 < zs.length; j++) {
					for (int k = 0; k + 1 < ys.length; k++) {
						collect(xs[i], zs[j], xs[i + 1], zs[j + 1], ys[k], ys[k + 1], parts, x0, z0, y0);
					}
				}
			}
			for (int x = 0; x < w; x++) {
				for (int z = 0; z < d; z++) {
					assertTrue(java.util.Arrays.equals(whole[x][z], parts[x][z]), "Runde " + round + " Spalte " + (x0 + x) + "," + (z0 + z));
				}
			}
		}
		// Nichts ist leer geblieben
		for (int[][] p : whole) {
			for (int[] q : p) {
				for (int v : q) {
					assertNotEquals(-1, v);
				}
			}
		}
	}

	private static int[] cuts(Random rnd, int from, int to) {
		Set<Integer> set = new java.util.TreeSet<>();
		set.add(from);
		set.add(to);
		for (int i = 0; i < 4; i++) {
			set.add(from + 1 + rnd.nextInt(to - from - 1));
		}
		return set.stream().mapToInt(Integer::intValue).toArray();
	}

	@Test
	void deepBlockAgreesWithBuilderUnderTheDeepLimit() {
		for (int x = -500; x < 500; x += 37) {
			for (int z = -500; z < 500; z += 41) {
				Column c = sampler.column(x, z);
				int limit = builder.deepLimit(c);
				int[] col = new int[400];
				builder.emit(c, x, z, -64, 336, (xx, zz, a, b, block) -> {
					for (int y = a; y < b; y++) {
						col[y + 64] = block;
					}
				});
				for (int y = -64; y <= Math.min(limit, 300); y++) {
					assertEquals(builder.deepBlock(y), col[y + 64], "x=" + x + " z=" + z + " y=" + y);
				}
			}
		}
	}

	@Test
	void columnsAreAPureFunction() {
		for (int i = 0; i < 200; i++) {
			int x = (i * 7919) % 6000 - 3000;
			int z = (i * 104729) % 6000 - 3000;
			assertEquals(sampler.column(x, z), sampler.column(x, z));
		}
	}

	@Test
	void worldHasLandSeaAndSeveralBiomes() {
		Set<String> biomes = new HashSet<>();
		int land = 0;
		int sea = 0;
		for (int x = -4000; x < 4000; x += 64) {
			for (int z = -4000; z < 4000; z += 64) {
				Column c = sampler.column(x, z);
				biomes.add(c.biome());
				if (c.top() >= sampler.seaLevel()) {
					land++;
				} else {
					sea++;
				}
			}
		}
		assertTrue(land > 0 && sea > 0, "Land " + land + ", Meer " + sea);
		assertTrue(biomes.size() >= 6, "Biome: " + biomes);
	}

	@Test
	void seaColumnsHaveWaterAndLandColumnsDoNot() {
		for (int x = -3000; x < 3000; x += 50) {
			for (int z = -3000; z < 3000; z += 50) {
				Column c = sampler.column(x, z);
				int[] water = {0};
				builder.emit(c, x, z, -64, 320, (xx, zz, a, b, block) -> {
					if (block == Blocks.WATER) {
						water[0] += b - a;
					}
				});
				if (c.top() < sampler.seaLevel() - 1) {
					assertEquals(sampler.seaLevel() - 1 - c.top(), water[0]);
				} else {
					assertEquals(0, water[0]);
				}
			}
		}
	}

	/**
	 * v1 hat Biomgrenzen an das Raster gebunden (Kanten an Chunk-Grenzen). Hier duerfen Grenzen in keiner
	 * Restklasse zu 16 oder 8 gehaeuft sein.
	 */
	@Test
	void biomeEdgesDoNotFollowTheChunkGrid() {
		int[] mod16 = new int[16];
		int total = 0;
		for (int z = -3000; z < 3000; z += 23) {
			String prev = sampler.biome(-3500, z);
			for (int x = -3499; x < 3500; x++) {
				String b = sampler.biome(x, z);
				if (!b.equals(prev)) {
					mod16[Math.floorMod(x, 16)]++;
					total++;
				}
				prev = b;
			}
		}
		assertTrue(total > 300, "zu wenige Grenzen: " + total);
		int max = 0;
		for (int c : mod16) {
			max = Math.max(max, c);
		}
		assertTrue(max < total * 0.15, "Grenzen haeufen sich an einer Restklasse: max " + max + " von " + total);
		int even8 = 0;
		for (int r = 0; r < 16; r++) {
			if (r % 8 == 0) {
				even8 += mod16[r];
			}
		}
		assertTrue(even8 < total * 0.2, "Grenzen haeufen sich an Vielfachen von 8: " + even8 + " von " + total);
	}

	@Test
	void neighbouringColumnsDoNotJump() {
		int steep = 0;
		int n = 0;
		for (int z = -3000; z < 3000; z += 31) {
			int prev = sampler.column(-3000, z).top();
			for (int x = -2999; x < 3000; x++) {
				int t = sampler.column(x, z).top();
				if (Math.abs(t - prev) > 12) {
					steep++;
				}
				n++;
				prev = t;
			}
		}
		assertTrue(steep < n / 1000, "Zu viele Spruenge: " + steep + " von " + n);
	}

	@Test
	void sameResultOnRepeatedBakeAndThreadCounts() throws Exception {
		MessageDigest ref = digest(sampler);
		for (int threads : new int[] {1, 5}) {
			PlanResult r = PlanRunner.run(DOC, ExtensionRegistry.of(List.of(new BaseExtension())), threads);
			FieldSource src = FieldSource.of(r.fields());
			assertEquals(java.util.HexFormat.of().formatHex(ref.digest()),
					java.util.HexFormat.of().formatHex(digest(new TerrainSampler(src, SEED, DOC.dimensions())).digest()), "Threads " + threads);
			ref = digest(sampler);
		}
	}

	@Test
	void referenceTerrainStaysFixed() throws Exception {
		// Aendert sich dieser Wert, hat sich das Gelaende geaendert (Erweiterungsversion anheben).
		assertEquals("bcb48554fbf5c87348a3fd497ec0789afb12d4783ca7235cf5d05cc0b88c8b0e", java.util.HexFormat.of().formatHex(digest(sampler).digest()));
	}

	private static MessageDigest digest(TerrainSampler s) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		for (int x = -2000; x < 2000; x += 29) {
			for (int z = -2000; z < 2000; z += 31) {
				Column c = s.column(x, z);
				md.update((c.top() + "|" + c.surface() + "|" + c.filler() + "|" + c.biome() + ";").getBytes());
			}
		}
		return md;
	}

	@Test
	void standardFieldIdsExistInTheBaseExtension() {
		ExtensionRegistry reg = ExtensionRegistry.of(List.of(new BaseExtension()));
		for (Id id : List.of(StandardFields.HEIGHT, StandardFields.MOISTURE, StandardFields.TEMPERATURE)) {
			assertTrue(reg.field(id).isPresent(), id.toString());
		}
	}

	@Test
	void spawnIsOnDryLandAndStable() {
		int[] a = Spawn.find(sampler, 4000);
		int[] b = Spawn.find(sampler, 4000);
		assertTrue(java.util.Arrays.equals(a, b));
		Column c = sampler.column(a[0], a[1]);
		assertTrue(c.top() >= sampler.seaLevel() + 2 || (a[0] == 0 && a[1] == 0), "Spawn " + c);
	}
}
