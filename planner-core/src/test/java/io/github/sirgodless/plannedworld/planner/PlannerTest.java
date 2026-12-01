package io.github.sirgodless.plannedworld.planner;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.planner.render.PlanRenderer;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Abnahme Phase 1: Plan Stufe A. Alle Tests laufen auf einem kleinen Raster (256 x 256 Zellen), das geht in Sekunden. */
class PlannerTest {

	private static final int WORLD = 8192;
	private static final int GRID = 256;
	private static final long SEED = 5L;
	private static final double TEST_SPACING = 640.0;

	private static Plan plan;

	@BeforeAll
	static void buildPlan() {
		plan = Planner.plan(config(SEED));
	}

	private static PlanConfig config(long seed) {
		// Fester Siedlungsabstand fuer den Testplan: Er soll viele Siedlungen, Strassen und Querungen enthalten, unabhaengig vom Standardwert
		return PlanConfig.defaults(seed, WORLD).withGridSize(GRID).withSettlementSpacing(TEST_SPACING);
	}

	private static byte[] png(Plan p) throws Exception {
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		ImageIO.write(PlanRenderer.render(p, 0), "png", bos);
		return bos.toByteArray();
	}

	// ---- Determinismus ----

	@Test
	void sameSeedGivesIdenticalPlanAndIdenticalPng() throws Exception {
		Plan again = Planner.plan(config(SEED));
		assertEquals(plan.checksum(), again.checksum());
		assertArrayEquals(png(plan), png(again));
	}

	@Test
	void differentSeedsGiveDifferentPlans() {
		assertNotEquals(plan.checksum(), Planner.plan(config(SEED + 1)).checksum());
	}

	@Test
	void checksumMatchesReferenceValue() {
		// Referenzwert: Aendert er sich, hat sich der Plan fuer denselben Seed geaendert. Dann PlannerInfo.PLAN_FORMAT_VERSION erhoehen
		// und den Wert hier bewusst anpassen.
		assertEquals(ReferenceValues.CHECKSUM_SEED_5_WORLD_8192_GRID_256, plan.checksum());
	}

	@Test
	void parallelReadsGiveTheSameAnswersAsSequentialReads() throws Exception {
		int n = 4000;
		double[] xs = new double[n];
		double[] zs = new double[n];
		float[] expected = new float[n];
		String[] expectedBiome = new String[n];
		for (int i = 0; i < n; i++) {
			xs[i] = (i * 7919L) % WORLD;
			zs[i] = (i * 104729L) % WORLD;
			expected[i] = plan.heightAt(xs[i], zs[i]);
			expectedBiome[i] = plan.biomeAt(xs[i], zs[i]);
		}
		ExecutorService pool = Executors.newFixedThreadPool(8);
		try {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int t = 0; t < 8; t++) {
				final int offset = t;
				results.add(pool.submit(() -> {
					for (int k = n - 1 - offset; k >= 0; k -= 8) {
						if (plan.heightAt(xs[k], zs[k]) != expected[k] || !plan.biomeAt(xs[k], zs[k]).equals(expectedBiome[k])) {
							return false;
						}
					}
					return true;
				}));
			}
			for (Future<Boolean> f : results) {
				assertTrue(f.get());
			}
		} finally {
			pool.shutdown();
		}
	}

	// ---- Gelaende, Meer ----

	@Test
	void worldBorderIsOcean() {
		int n = plan.gridSize();
		for (int i = 0; i < n; i++) {
			assertTrue((plan.flagsCell(i, 0) & Plan.FLAG_OCEAN) != 0);
			assertTrue((plan.flagsCell(i, n - 1) & Plan.FLAG_OCEAN) != 0);
			assertTrue((plan.flagsCell(0, i) & Plan.FLAG_OCEAN) != 0);
			assertTrue((plan.flagsCell(n - 1, i) & Plan.FLAG_OCEAN) != 0);
		}
	}

	@Test
	void landIsAboveAndOceanBelowSeaLevel() {
		int n = plan.gridSize();
		float sea = plan.config().seaLevel();
		int land = 0;
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int f = plan.flagsCell(x, z);
				if ((f & Plan.FLAG_OCEAN) != 0) {
					assertTrue(plan.heightCell(x, z) < sea);
				} else {
					land++;
					assertTrue(plan.heightCell(x, z) >= sea, "Land unter dem Meeresspiegel bei " + x + "," + z);
					assertTrue(plan.heightCell(x, z) <= plan.config().maxHeightY());
				}
			}
		}
		assertTrue(land > n * n / 20, "Es gibt kaum Land");
	}

	// ---- Hydrologie ----

	@Test
	void riversFlowDownhillAndEndInWater() {
		assertFalse(plan.rivers().isEmpty(), "Der Testplan hat keine Fluesse");
		int n = plan.gridSize();
		double cell = plan.cellSizeBlocks();
		for (Plan.River r : plan.rivers()) {
			for (int i = 1; i < r.x().length; i++) {
				assertTrue(r.waterLevel()[i] <= r.waterLevel()[i - 1] + 1e-3f, "Fluss " + r.id() + " steigt an Punkt " + i);
			}
			int last = r.x().length - 1;
			int cx = (int) (r.x()[last] / cell);
			int cz = (int) (r.z()[last] / cell);
			int f = plan.flagsCell(Math.min(cx, n - 1), Math.min(cz, n - 1));
			assertTrue((f & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE | Plan.FLAG_RIVER)) != 0, "Fluss " + r.id() + " endet auf trockenem Land");
		}
	}

	@Test
	void riverWidthsRespectTheMinimumAndMaximum() {
		PlanConfig c = plan.config();
		for (Plan.River r : plan.rivers()) {
			for (float w : r.width()) {
				assertTrue(w >= c.minRiverWidth() - 1e-3, "Fluss schmaler als die Mindestbreite: " + w);
				assertTrue(w <= c.maxRiverWidth() * Math.max(1.0, c.terrainScale()) + 1e-3, "Fluss breiter als erlaubt: " + w);
			}
		}
	}

	@Test
	void lakeCellsAreFlatWaterAboveTheirBed() {
		int n = plan.gridSize();
		Map<Float, Integer> levels = new HashMap<>();
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				if ((plan.flagsCell(x, z) & Plan.FLAG_LAKE) != 0) {
					float level = plan.waterLevelCell(x, z);
					assertFalse(Float.isNaN(level));
					assertTrue(plan.heightCell(x, z) < level, "Seebett nicht unter dem Wasser");
					levels.merge(level, 1, Integer::sum);
				}
			}
		}
		int totalLakeCells = levels.values().stream().mapToInt(Integer::intValue).sum();
		int fromLakes = plan.lakes().stream().mapToInt(Plan.Lake::cells).sum();
		assertEquals(fromLakes, totalLakeCells);
	}

	// ---- Biome ----

	@Test
	void biomeIndicesAreValidAndOceanCellsHaveOceanBiomes() {
		int n = plan.gridSize();
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int idx = plan.biomeIndexCell(x, z);
				assertTrue(idx >= 0 && idx < plan.biomeIds().size());
				if ((plan.flagsCell(x, z) & Plan.FLAG_OCEAN) != 0 && plan.heightCell(x, z) < plan.config().seaLevel() - 1.5f) {
					assertTrue(plan.biomeIds().get(idx).endsWith("ocean"), "Meer mit Landbiom: " + plan.biomeIds().get(idx));
				}
			}
		}
	}

	@Test
	void noDesertNextToWater() {
		// Feuchte kommt auch aus der Naehe zu Wasser: Direkt am Fluss liegt keine Wueste.
		double cell = plan.cellSizeBlocks();
		for (Plan.River r : plan.rivers()) {
			for (int i = 0; i < r.x().length; i++) {
				String biome = plan.biomeAt(r.x()[i], r.z()[i]);
				assertNotEquals("minecraft:desert", biome, "Wueste am Fluss " + r.id() + " bei " + r.x()[i] + "," + r.z()[i] + " (Zelle " + cell + ")");
			}
		}
	}

	// ---- Siedlungen ----

	@Test
	void settlementsStandOnLandWithMinimumSpacing() {
		List<Plan.Settlement> s = plan.settlements();
		assertTrue(s.size() >= 3, "Zu wenige Siedlungen: " + s.size());
		double spacing = plan.config().settlementSpacingBlocks();
		for (int i = 0; i < s.size(); i++) {
			Plan.Settlement a = s.get(i);
			int cx = (int) (a.x() / plan.cellSizeBlocks());
			int cz = (int) (a.z() / plan.cellSizeBlocks());
			assertEquals(0, plan.flagsCell(cx, cz) & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE | Plan.FLAG_RIVER), "Siedlung " + i + " im Wasser");
			for (int j = i + 1; j < s.size(); j++) {
				Plan.Settlement b = s.get(j);
				double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
				assertTrue(d >= spacing - plan.cellSizeBlocks(), "Siedlungen " + i + " und " + j + " zu nah: " + d);
			}
		}
	}

	@Test
	void settlementsAreOnGentleGround() {
		double cell = plan.cellSizeBlocks();
		double limit = plan.config().maxSettlementSlope() * 1.5;
		for (Plan.Settlement s : plan.settlements()) {
			double dx = plan.heightAt(s.x() + cell, s.z()) - plan.heightAt(s.x() - cell, s.z());
			double dz = plan.heightAt(s.x(), s.z() + cell) - plan.heightAt(s.x(), s.z() - cell);
			double slope = Math.hypot(dx, dz) / (2 * cell);
			assertTrue(slope <= limit, "Siedlung " + s.id() + " am Hang: " + slope);
		}
	}

	// ---- Strassen und Querungen ----

	@Test
	void roadsNeverEnterOceanOrLakes() {
		assertFalse(plan.roads().isEmpty(), "Der Testplan hat keine Strassen");
		double cell = plan.cellSizeBlocks();
		int n = plan.gridSize();
		for (Plan.Road r : plan.roads()) {
			for (int i = 0; i < r.x().length; i++) {
				int cx = Math.min(n - 1, (int) (r.x()[i] / cell));
				int cz = Math.min(n - 1, (int) (r.z()[i] / cell));
				assertEquals(0, plan.flagsCell(cx, cz) & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE), "Strasse " + r.id() + " im Wasser bei Punkt " + i);
			}
		}
	}

	@Test
	void roadsConnectSettlementsOfTheSameLandmass() {
		int n = plan.gridSize();
		double cell = plan.cellSizeBlocks();
		// Landmassen (ohne Meer und Seen)
		int[] land = new int[n * n];
		java.util.Arrays.fill(land, -1);
		int id = 0;
		int[] queue = new int[n * n];
		for (int s = 0; s < n * n; s++) {
			if (land[s] != -1 || (plan.flagsCell(s % n, s / n) & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) != 0) {
				continue;
			}
			int head = 0;
			int tail = 0;
			queue[tail++] = s;
			land[s] = id;
			while (head < tail) {
				int cur = queue[head++];
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						int nx = cur % n + dx;
						int nz = cur / n + dz;
						if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
							continue;
						}
						int ni = nz * n + nx;
						if (land[ni] == -1 && (plan.flagsCell(nx, nz) & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) == 0) {
							land[ni] = id;
							queue[tail++] = ni;
						}
					}
				}
			}
			id++;
		}
		// Strassen-Zusammenhang
		List<Plan.Settlement> s = plan.settlements();
		int[] uf = new int[s.size()];
		for (int i = 0; i < uf.length; i++) {
			uf[i] = i;
		}
		for (Plan.Road r : plan.roads()) {
			uf[find(uf, r.from())] = find(uf, r.to());
		}
		Map<Integer, Map<Integer, Integer>> perLandmass = new HashMap<>();
		for (int i = 0; i < s.size(); i++) {
			int lm = land[(int) (s.get(i).z() / cell) * n + (int) (s.get(i).x() / cell)];
			perLandmass.computeIfAbsent(lm, k -> new HashMap<>()).merge(find(uf, i), 1, Integer::sum);
		}
		for (Map.Entry<Integer, Map<Integer, Integer>> e : perLandmass.entrySet()) {
			int total = e.getValue().values().stream().mapToInt(Integer::intValue).sum();
			int biggest = e.getValue().values().stream().mapToInt(Integer::intValue).max().orElse(0);
			if (total >= 2) {
				assertTrue(biggest >= Math.ceil(total * 0.9), "Landmasse " + e.getKey() + ": nur " + biggest + " von " + total + " Siedlungen sind durch Strassen verbunden");
			}
		}
	}

	private static int find(int[] uf, int a) {
		while (uf[a] != a) {
			uf[a] = uf[uf[a]];
			a = uf[a];
		}
		return a;
	}

	@Test
	void crossingsSitOnRiversAndMatchTheirSpan() {
		PlanConfig c = plan.config();
		double cell = plan.cellSizeBlocks();
		int n = plan.gridSize();
		assertFalse(plan.crossings().isEmpty(), "Der Testplan hat keine Querungen");
		for (Plan.Crossing x : plan.crossings()) {
			assertTrue(x.x() >= 0 && x.x() < c.worldSizeBlocks() && x.z() >= 0 && x.z() < c.worldSizeBlocks());
			int cx = Math.min(n - 1, (int) (x.x() / cell));
			int cz = Math.min(n - 1, (int) (x.z() / cell));
			boolean nearRiver = false;
			for (int dz = -1; dz <= 1; dz++) {
				for (int dx = -1; dx <= 1; dx++) {
					int nx = Math.min(n - 1, Math.max(0, cx + dx));
					int nz = Math.min(n - 1, Math.max(0, cz + dz));
					nearRiver |= (plan.flagsCell(nx, nz) & Plan.FLAG_RIVER) != 0;
				}
			}
			assertTrue(nearRiver, "Querung " + x.id() + " nicht an einem Fluss");
			assertEquals(1.0, Math.hypot(x.dirX(), x.dirZ()), 1e-9);
			assertTrue(x.span() >= c.minRiverWidth() - 1e-3);
			Plan.CrossingType expected = x.span() <= c.fordMaxSpan() ? Plan.CrossingType.FORD
					: (x.span() <= c.simpleBridgeMaxSpan() ? Plan.CrossingType.SIMPLE_BRIDGE : Plan.CrossingType.ARCH_BRIDGE);
			assertEquals(expected, x.type());
			assertTrue(x.deckHeight() >= plan.heightAt(x.x(), x.z()), "Deck unter dem Gelaende");
			assertTrue(x.roadId() >= 0 && x.roadId() < plan.roads().size() + 1);
		}
	}

	// ---- Massstab und Groesse ----

	@Test
	void terrainScaleChangesTheLandscapeAndKeepsMinimumWidths() {
		Plan big = Planner.plan(config(SEED).withTerrainScale(2.0));
		Plan small = Planner.plan(config(SEED).withTerrainScale(0.5));
		assertNotEquals(plan.checksum(), big.checksum());
		assertNotEquals(plan.checksum(), small.checksum());
		for (Plan p : List.of(big, small)) {
			for (Plan.River r : p.rivers()) {
				for (float w : r.width()) {
					assertTrue(w >= p.config().minRiverWidth() - 1e-3);
				}
			}
		}
	}

	@Test
	void settlementSpacingDoesNotDependOnTheTerrainScale() {
		for (double s : new double[] {0.5, 2.0}) {
			Plan p = Planner.plan(config(SEED).withTerrainScale(s));
			for (int i = 0; i < p.settlements().size(); i++) {
				for (int j = i + 1; j < p.settlements().size(); j++) {
					double d = Math.hypot(p.settlements().get(i).x() - p.settlements().get(j).x(), p.settlements().get(i).z() - p.settlements().get(j).z());
					assertTrue(d >= p.config().settlementSpacingBlocks() - p.cellSizeBlocks());
				}
			}
		}
	}

	@Test
	void otherWorldSizesAndGridsWork() {
		for (int world : new int[] {2048, 16384}) {
			Plan p = Planner.plan(PlanConfig.defaults(7, world).withGridSize(128));
			assertEquals(128, p.gridSize());
			assertEquals((double) world / 128, p.cellSizeBlocks(), 1e-9);
			assertFalse(p.checksum().isEmpty());
		}
	}

	// ---- Flussform ----

	private static double distToSegments(double px, double pz, Plan.River r) {
		double best = Double.MAX_VALUE;
		for (int i = 0; i + 1 < r.x().length; i++) {
			double ax = r.x()[i];
			double az = r.z()[i];
			double dx = r.x()[i + 1] - ax;
			double dz = r.z()[i + 1] - az;
			double l2 = dx * dx + dz * dz;
			double f = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));
			best = Math.min(best, Math.hypot(ax + f * dx - px, az + f * dz - pz));
		}
		return best;
	}

	private static double turnAngleDegrees(Plan.River r, int i) {
		double ax = r.x()[i] - r.x()[i - 1];
		double az = r.z()[i] - r.z()[i - 1];
		double bx = r.x()[i + 1] - r.x()[i];
		double bz = r.z()[i + 1] - r.z()[i];
		double la = Math.hypot(ax, az);
		double lb = Math.hypot(bx, bz);
		if (la < 1e-9 || lb < 1e-9) {
			return 0;
		}
		double cos = Math.max(-1, Math.min(1, (ax * bx + az * bz) / (la * lb)));
		return Math.toDegrees(Math.acos(cos));
	}

	@Test
	void riversHaveNoSharpKinks() {
		for (Plan.River r : plan.rivers()) {
			for (int i = 1; i + 1 < r.x().length; i++) {
				assertTrue(turnAngleDegrees(r, i) <= 50.0, "Fluss " + r.id() + " knickt an Punkt " + i + " um " + turnAngleDegrees(r, i) + " Grad");
			}
		}
	}

	@Test
	void riverWidthChangesGraduallyAlongTheRiver() {
		for (Plan.River r : plan.rivers()) {
			for (int i = 0; i + 1 < r.width().length; i++) {
				double a = r.width()[i];
				double b = r.width()[i + 1];
				assertTrue(Math.abs(a - b) <= Math.max(1.0, 0.15 * Math.max(a, b)), "Fluss " + r.id() + " wird zwischen Punkt " + i + " und " + (i + 1) + " abrupt breiter: " + a + " -> " + b);
			}
		}
	}

	@Test
	void longRiversWindInsteadOfRunningStraight() {
		double cell = plan.cellSizeBlocks();
		double sum = 0;
		int count = 0;
		for (Plan.River r : plan.rivers()) {
			int last = r.x().length - 1;
			double chord = Math.hypot(r.x()[last] - r.x()[0], r.z()[last] - r.z()[0]);
			if (chord < 30 * cell) {
				continue;
			}
			double length = 0;
			for (int i = 0; i < last; i++) {
				length += Math.hypot(r.x()[i + 1] - r.x()[i], r.z()[i + 1] - r.z()[i]);
			}
			sum += length / chord;
			count++;
		}
		assertTrue(count > 0, "Keine langen Fluesse im Testplan");
		assertTrue(sum / count >= 1.05, "Fluesse sind zu gerade, mittlere Kruemmung " + (sum / count));
	}

	@Test
	void tributariesJoinTheLineOfTheirTargetRiver() {
		double cell = plan.cellSizeBlocks();
		int n = plan.gridSize();
		int joined = 0;
		for (Plan.River r : plan.rivers()) {
			int last = r.x().length - 1;
			int cx = Math.min(n - 1, (int) (r.x()[last] / cell));
			int cz = Math.min(n - 1, (int) (r.z()[last] / cell));
			if ((plan.flagsCell(cx, cz) & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) != 0) {
				continue;
			}
			double best = Double.MAX_VALUE;
			for (Plan.River other : plan.rivers()) {
				if (other.id() != r.id()) {
					best = Math.min(best, distToSegments(r.x()[last], r.z()[last], other));
				}
			}
			assertTrue(best <= 0.3 * cell, "Fluss " + r.id() + " muendet nicht in einen anderen Fluss, Abstand " + best);
			joined++;
		}
		assertTrue(joined > 0, "Keine Zufluesse im Testplan");
	}

	@Test
	void riverRasterMatchesTheDrawnLines() {
		double cell = plan.cellSizeBlocks();
		int n = plan.gridSize();
		int checked = 0;
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				if ((plan.flagsCell(x, z) & Plan.FLAG_RIVER) == 0) {
					continue;
				}
				double px = (x + 0.5) * cell;
				double pz = (z + 0.5) * cell;
				double best = Double.MAX_VALUE;
				for (Plan.River r : plan.rivers()) {
					best = Math.min(best, distToSegments(px, pz, r));
				}
				assertTrue(best <= 1.5 * cell, "Flusszelle " + x + "," + z + " liegt " + best + " Bloecke neben jeder Flusslinie");
				checked++;
			}
		}
		assertTrue(checked > 0);
	}

	@Test
	void crossingsLieOnTheDrawnRiverLines() {
		double cell = plan.cellSizeBlocks();
		for (Plan.Crossing x : plan.crossings()) {
			double best = Double.MAX_VALUE;
			for (Plan.River r : plan.rivers()) {
				best = Math.min(best, distToSegments(x.x(), x.z(), r));
			}
			assertTrue(best <= 1.5 * cell, "Querung " + x.id() + " liegt " + best + " Bloecke neben jedem Fluss");
		}
	}

	@Test
	void riverPointsStayOnLandExceptTheMouth() {
		double cell = plan.cellSizeBlocks();
		int n = plan.gridSize();
		for (Plan.River r : plan.rivers()) {
			int last = r.x().length - 1;
			for (int i = 0; i < last; i++) {
				// Die Muendung liegt auf einer Wasserzelle: Punkte innerhalb einer Zelle vor dem Ende duerfen schon im Wasser liegen.
				if (Math.hypot(r.x()[i] - r.x()[last], r.z()[i] - r.z()[last]) <= 1.1 * cell) {
					continue;
				}
				int cx = Math.min(n - 1, (int) (r.x()[i] / cell));
				int cz = Math.min(n - 1, (int) (r.z()[i] / cell));
				assertEquals(0, plan.flagsCell(cx, cz) & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE), "Fluss " + r.id() + " liegt an Punkt " + i + " im Wasser");
			}
		}
	}

	// ---- Landmassen und Strassenform ----

	/** Anzahl getrennter Landmassen (8er-Nachbarschaft, Seen zaehlen als Land) und Landanteil. */
	private static double[] landStats(Plan p) {
		int n = p.gridSize();
		boolean[] seen = new boolean[n * n];
		int[] queue = new int[n * n];
		int masses = 0;
		long land = 0;
		for (int s = 0; s < n * n; s++) {
			if (seen[s] || (p.flagsCell(s % n, s / n) & Plan.FLAG_OCEAN) != 0) {
				continue;
			}
			int head = 0;
			int tail = 0;
			queue[tail++] = s;
			seen[s] = true;
			while (head < tail) {
				int cur = queue[head++];
				land++;
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						int nx = cur % n + dx;
						int nz = cur / n + dz;
						if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
							continue;
						}
						int ni = nz * n + nx;
						if (!seen[ni] && (p.flagsCell(nx, nz) & Plan.FLAG_OCEAN) == 0) {
							seen[ni] = true;
							queue[tail++] = ni;
						}
					}
				}
			}
			masses++;
		}
		return new double[] {masses, (double) land / (n * n)};
	}

	@Test
	void landmassesVaryFromSeedToSeed() {
		java.util.Set<Integer> massCounts = new java.util.HashSet<>();
		double minLand = 1;
		double maxLand = 0;
		int maxMasses = 0;
		for (long seed = 1; seed <= 16; seed++) {
			double[] st = landStats(Planner.plan(PlanConfig.defaults(seed, 8192).withGridSize(192)));
			massCounts.add((int) st[0]);
			minLand = Math.min(minLand, st[1]);
			maxLand = Math.max(maxLand, st[1]);
			maxMasses = Math.max(maxMasses, (int) st[0]);
			assertTrue(st[1] > 0.03, "Seed " + seed + ": fast kein Land (" + st[1] + ")");
			assertTrue(st[1] < 0.80, "Seed " + seed + ": fast nur Land (" + st[1] + ")");
		}
		assertTrue(massCounts.size() >= 5, "Zu wenig Vielfalt bei der Zahl der Landmassen: " + massCounts);
		assertTrue(maxMasses >= 5, "Es entstehen nie mehrere Inseln oder Kontinente, groesste Zahl: " + maxMasses);
		assertTrue(maxLand - minLand >= 0.15, "Der Landanteil schwankt zu wenig: " + minLand + " bis " + maxLand);
	}

	@Test
	void landmassIsSpreadOverTheWorldInsteadOfOneBlob() {
		// In grossen Welten liegen Land und Meer verteilt: Land in mindestens 3 der 4 Viertel
		for (long seed = 1; seed <= 6; seed++) {
			Plan p = Planner.plan(PlanConfig.defaults(seed, 32768).withGridSize(192));
			int n = p.gridSize();
			int quarters = 0;
			for (int q = 0; q < 4; q++) {
				int x0 = (q % 2) * n / 2;
				int z0 = (q / 2) * n / 2;
				int land = 0;
				for (int z = z0; z < z0 + n / 2; z++) {
					for (int x = x0; x < x0 + n / 2; x++) {
						if ((p.flagsCell(x, z) & Plan.FLAG_OCEAN) == 0) {
							land++;
						}
					}
				}
				if (land > n * n / 4 / 20) {
					quarters++;
				}
			}
			assertTrue(quarters >= 3, "Seed " + seed + ": Land nur in " + quarters + " Vierteln");
		}
	}

	@Test
	void worldWithoutContinentsOrIslandsIsAllOceanAndDoesNotCrash() {
		Plan p = Planner.plan(PlanConfig.defaults(5, 4096).withGridSize(128).withLandmass(5200, 0.0, 0.0));
		assertEquals(0, p.settlements().size());
		assertEquals(0, p.roads().size());
		assertEquals(0, p.rivers().size());
		assertEquals(0.0, landStats(p)[1], 1e-9);
	}

	@Test
	void moreContinentsMeanMoreLand() {
		double few = 0;
		double many = 0;
		for (long seed = 1; seed <= 6; seed++) {
			few += landStats(Planner.plan(PlanConfig.defaults(seed, 8192).withGridSize(160).withLandmass(5200, 0.2, 0.0)))[1];
			many += landStats(Planner.plan(PlanConfig.defaults(seed, 8192).withGridSize(160).withLandmass(5200, 1.0, 1.0)))[1];
		}
		assertTrue(many > few * 1.5, "Dichte hat kaum Einfluss: wenig " + few + ", viel " + many);
	}

	@Test
	void roadsAreNeverStraightBetweenTwoVillages() {
		double cell = plan.cellSizeBlocks();
		int checked = 0;
		for (Plan.Road r : plan.roads()) {
			int last = r.x().length - 1;
			double chord = Math.hypot(r.x()[last] - r.x()[0], r.z()[last] - r.z()[0]);
			if (chord < 12 * cell) {
				continue;
			}
			double dx = r.x()[last] - r.x()[0];
			double dz = r.z()[last] - r.z()[0];
			double maxDev = 0;
			for (int i = 0; i <= last; i++) {
				maxDev = Math.max(maxDev, Math.abs((r.x()[i] - r.x()[0]) * dz - (r.z()[i] - r.z()[0]) * dx) / chord);
			}
			assertTrue(maxDev >= 0.02 * chord, "Strasse " + r.id() + " ist fast gerade: groesste Abweichung " + maxDev + " bei " + chord + " Bloecken Luftlinie");
			checked++;
		}
		assertTrue(checked > 0);
	}

	@Test
	void roadsHaveNoSharpKinks() {
		for (Plan.Road r : plan.roads()) {
			for (int i = 1; i + 1 < r.x().length; i++) {
				double ax = r.x()[i] - r.x()[i - 1];
				double az = r.z()[i] - r.z()[i - 1];
				double bx = r.x()[i + 1] - r.x()[i];
				double bz = r.z()[i + 1] - r.z()[i];
				double la = Math.hypot(ax, az);
				double lb = Math.hypot(bx, bz);
				if (la < 1e-9 || lb < 1e-9) {
					continue;
				}
				double cos = Math.max(-1, Math.min(1, (ax * bx + az * bz) / (la * lb)));
				assertTrue(Math.toDegrees(Math.acos(cos)) <= 75.0, "Strasse " + r.id() + " knickt an Punkt " + i + " um " + Math.toDegrees(Math.acos(cos)) + " Grad");
			}
		}
	}

	@Test
	void defaultSettlementSpacingIsSparseAndRespected() {
		PlanConfig cfg = PlanConfig.defaults(3, 16384).withGridSize(512);
		assertEquals(2500.0, cfg.settlementSpacingBlocks(), 0.0);
		Plan p = Planner.plan(cfg);
		assertFalse(p.settlements().isEmpty(), "Auch bei grossem Abstand muss es Siedlungen geben");
		assertTrue(p.settlements().size() <= 80, "Zu viele Siedlungen fuer den Standardabstand: " + p.settlements().size());
		for (int i = 0; i < p.settlements().size(); i++) {
			for (int j = i + 1; j < p.settlements().size(); j++) {
				double d = Math.hypot(p.settlements().get(i).x() - p.settlements().get(j).x(), p.settlements().get(i).z() - p.settlements().get(j).z());
				assertTrue(d >= cfg.settlementSpacingBlocks() - p.cellSizeBlocks(), "Siedlungen " + i + " und " + j + " zu nah: " + d);
			}
		}
	}

	@Test
	void smallerSpacingGivesMoreSettlements() {
		int sparse = 0;
		int dense = 0;
		for (long seed = 1; seed <= 4; seed++) {
			PlanConfig base = PlanConfig.defaults(seed, 8192).withGridSize(256);
			sparse += Planner.plan(base.withSettlementSpacing(1200)).settlements().size();
			dense += Planner.plan(base.withSettlementSpacing(400)).settlements().size();
		}
		assertTrue(dense > sparse * 3, "Der Abstand wirkt kaum auf die Zahl der Siedlungen: dicht " + dense + ", duenn " + sparse);
	}

	// ---- Wassermenge und Querungen ----

	private static long lakeCells(Plan p) {
		long cells = 0;
		for (Plan.Lake l : p.lakes()) {
			cells += l.cells();
		}
		return cells;
	}

	@Test
	void lakeAmountZeroGivesNoLakesAndMoreGivesMoreLakeCells() {
		PlanConfig base = config(SEED);
		Plan none = Planner.plan(base.withWater(0.0, base.riverDensity()));
		Plan many = Planner.plan(base.withWater(2.0, base.riverDensity()));
		assertEquals(0, none.lakes().size());
		assertTrue(lakeCells(many) > lakeCells(plan), "mehr lakeAmount muss mehr Seeflaeche geben");
		assertTrue(lakeCells(plan) >= lakeCells(none));
	}

	@Test
	void riverDensityZeroGivesNoRiversAndNoCrossings() {
		PlanConfig base = config(SEED);
		Plan dry = Planner.plan(base.withWater(base.lakeAmount(), 0.0));
		assertEquals(0, dry.rivers().size());
		assertEquals(0, dry.crossings().size());
		assertTrue(Planner.plan(base.withWater(base.lakeAmount(), 3.0)).rivers().size() >= plan.rivers().size());
	}

	@Test
	void defaultsHaveLessLakeWaterThanOldValues() {
		// Alter Grundwert war lakeAmount 1.0
		PlanConfig base = config(SEED);
		assertTrue(lakeCells(plan) <= lakeCells(Planner.plan(base.withWater(1.0, base.riverDensity()))));
	}

	@Test
	void bridgeCostsDoNotIncreaseCrossingsAndKeepRoadsConnected() {
		PlanConfig base = config(SEED);
		Plan cheap = Planner.plan(base.withBridges(0.0, 0.0));
		assertTrue(plan.crossings().size() <= cheap.crossings().size(),
				"Kosten je Querung duerfen die Zahl der Querungen nicht erhoehen: " + plan.crossings().size() + " > " + cheap.crossings().size());
		assertEquals(cheap.roads().size(), plan.roads().size(), "Strassen muessen trotz Kosten verbunden bleiben");
	}

	@Test
	void crossingsOfOneRoadAreRarelyCloserThanMinimumDistance() {
		Map<Integer, List<Plan.Crossing>> byRoad = new HashMap<>();
		for (Plan.Crossing x : plan.crossings()) {
			byRoad.computeIfAbsent(x.roadId(), k -> new ArrayList<>()).add(x);
		}
		int pairs = 0;
		for (List<Plan.Crossing> l : byRoad.values()) {
			for (int i = 0; i < l.size(); i++) {
				for (int j = i + 1; j < l.size(); j++) {
					if (Math.hypot(l.get(i).x() - l.get(j).x(), l.get(i).z() - l.get(j).z()) < plan.config().minCrossingDistance()) {
						pairs++;
					}
				}
			}
		}
		// Unvermeidbare Doppelquerungen gibt es (Flussschleifen, Zufluesse), sie bleiben aber die Ausnahme
		assertTrue(pairs <= Math.max(2, plan.crossings().size() / 5), "zu viele Querungen direkt hintereinander: " + pairs);
	}
}
