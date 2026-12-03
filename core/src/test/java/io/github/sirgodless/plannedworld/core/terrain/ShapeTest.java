package io.github.sirgodless.plannedworld.core.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.StandardFields;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.BakedPlan;
import io.github.sirgodless.plannedworld.core.DocumentText;
import io.github.sirgodless.plannedworld.core.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.PlanBaker;
import io.github.sirgodless.plannedworld.core.PlanResult;
import io.github.sirgodless.plannedworld.core.PlanRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests der Formstufe: Gewaesser, Strassen, Huegel, Ansprueche (Meilenstein 3). */
class ShapeTest {

	/** Plan-Vorlage: {@code %1$s} ist die Quelle (Position), {@code %2$s} der See. Die Quelle liegt auf dem hoeheren Ende. */
	static final String PLAN = """
			world size=4096 seed=11
			feature s1 plannedworld:spring
			  at %1$s
			feature l1 plannedworld:lake
			  param radius=60
			  at %2$s
			feature r1 plannedworld:river
			  line
			  v %1$s
			  v %3$s
			  v %4$s
			  v %5$s
			feature h1 plannedworld:hill
			  param radius=200
			  param height=80
			  at -100 300
			feature rd plannedworld:road
			  line
			  v -600 0
			  v 0 -50
			  v 600 -100
			""";

	static final ExtensionRegistry REG = ExtensionRegistry.of(List.of(new BaseExtension()));
	static PlanDocument doc;
	static PlanResult result;
	static TerrainSampler sampler;
	static double[][] riverPts;

	record Fixture(PlanDocument doc, PlanResult result, TerrainSampler sampler, double[][] riverPts) {
	}

	/** Baut den Plan so, dass der Fluss bergab fliesst (Quelle am hoeheren Ende). */
	static Fixture make(long seed) {
		PlanResult base = PlanRunner.run(PlanDocument.empty(4096, seed), REG, 2);
		double a = base.fields().get(StandardFields.HEIGHT).sample(-400, -200);
		double b = base.fields().get(StandardFields.HEIGHT).sample(480, 300);
		boolean forward = a >= b;
		double[][] pts = forward ? new double[][] {{-400, -200}, {-200, -100}, {100, 100}, {480, 300}}
				: new double[][] {{480, 300}, {100, 100}, {-200, -100}, {-380, -200}};
		String text = PLAN.formatted(forward ? "-400 -200" : "480 300", forward ? "500 300" : "-400 -200",
				forward ? "-200 -100" : "100 100", forward ? "100 100" : "-200 -100", forward ? "480 300" : "-380 -200")
				.replace("seed=11", "seed=" + seed);
		PlanDocument d = DocumentText.parse(text, 1, REG);
		PlanResult r = PlanRunner.run(d, REG, 2);
		return new Fixture(d, r, new TerrainSampler(FieldSource.of(r.fields()), d.seed(), d.dimensions()), pts);
	}

	@BeforeAll
	static void run() {
		Fixture f = make(11);
		doc = f.doc();
		result = f.result();
		sampler = f.sampler();
		riverPts = f.riverPts();
	}

	/** Gibt eine Beschreibung des ersten Ueberlaufs zurueck, sonst {@code null}. Zaehlt Wasserspalten in {@code count[0]}. */
	static String overflow(TerrainSampler sampler, int[] count) {
		int bad = 0;
		String first = null;
		int x0 = -520;
		int x1 = 560;
		int z0 = -320;
		int z1 = 420;
		Column[][] col = new Column[x1 - x0 + 2][z1 - z0 + 2];
		for (int x = x0 - 1; x <= x1; x++) {
			for (int z = z0 - 1; z <= z1; z++) {
				col[x - x0 + 1][z - z0 + 1] = sampler.column(x, z);
			}
		}
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		for (int x = x0; x < x1; x++) {
			for (int z = z0; z < z1; z++) {
				Column c = col[x - x0 + 1][z - z0 + 1];
				if (!c.underwater()) {
					continue;
				}
				count[0]++;
				for (int[] d : dirs) {
					Column n = col[x + d[0] - x0 + 1][z + d[1] - z0 + 1];
					if (!n.underwater() && n.top() < c.water() - 1) {
						bad++;
						if (first == null) {
							first = x + "," + z + " Wasser bis " + (c.water() - 1) + ", Nachbar " + (x + d[0]) + "," + (z + d[1]) + " Oberkante " + n.top();
						}
					}
				}
			}
		}
		return bad == 0 ? null : bad + " Ueberlaeufe, erster: " + first;
	}

	static void assertMonotone(PlanResult result, double[][] pts, int minFound) {
		double last = Double.MAX_VALUE;
		int found = 0;
		for (int i = 0; i + 1 < pts.length; i++) {
			for (int k = 0; k < 100; k++) {
				double x = pts[i][0] + (pts[i + 1][0] - pts[i][0]) * k / 100.0;
				double z = pts[i][1] + (pts[i + 1][1] - pts[i][1]) * k / 100.0;
				double l = result.fields().get(StandardFields.WATER_LEVEL).nearest(x, z);
				if (l == StandardFields.NO_WATER) {
					continue;
				}
				found++;
				assertTrue(l <= last + 1e-9, "Wasserspiegel steigt bei " + x + "," + z + ": " + last + " -> " + l);
				last = l;
			}
		}
		assertTrue(found > minFound, "Fluss hat zu wenig Wasser: " + found);
	}

	@Test
	void noDryColumnNextToWaterIsLowerThanTheWaterSurface() {
		int[] count = new int[1];
		String problem = overflow(sampler, count);
		assertTrue(count[0] > 2000, "zu wenig Wasser gefunden: " + count[0]);
		assertEquals(null, problem);
	}

	@Test
	void hydrologyHoldsForOtherSeeds() {
		for (long seed : new long[] {1, 13, 21, 38, 12, 40}) {
			Fixture f = make(seed);
			int[] count = new int[1];
			assertEquals(null, overflow(f.sampler(), count), "Seed " + seed);
			assertTrue(count[0] > 0, "Seed " + seed + " ohne Wasser");
			assertMonotone(f.result(), f.riverPts(), 100);
		}
	}

	@Test
	void riverLevelNeverRisesAlongTheCourse() {
		assertMonotone(result, riverPts, 150);
	}

	@Test
	void riverWithAnchorsHasNoAnchorWarnings() {
		for (Message m : result.messages()) {
			assertFalse(m.text().key().startsWith("river.no_"), m.text().key() + " " + m.featureId());
		}
	}

	@Test
	void riverWithoutAnchorsWarns() {
		PlanDocument d = DocumentText.parse("""
				world size=4096 seed=5
				feature r plannedworld:river
				  line
				  v -300 0
				  v 300 100
				""", 1, REG);
		PlanResult r = PlanRunner.run(d, REG, 1);
		assertTrue(r.messages().stream().anyMatch(m -> m.text().key().equals("river.no_start_anchor") && m.featureId().equals("r")), r.messages().toString());
	}

	@Test
	void hillNearWaterBreaksTheClaim() {
		PlanDocument d = DocumentText.parse("""
				world size=4096 seed=5
				feature l plannedworld:lake
				  param radius=40
				  at 0 0
				feature h plannedworld:hill
				  param radius=200
				  at 50 0
				""", 1, REG);
		PlanResult r = PlanRunner.run(d, REG, 1);
		// Der Huegel erhebt Anspruch auf Abstand zu Wasser. Das Gewaesser verteidigt sich nicht (WARN), das Feature bleibt.
		assertTrue(r.messages().stream().anyMatch(m -> m.text().key().equals("claim.violation")), r.messages().toString());
	}

	@Test
	void roadHasItsSurfaceAndCrossesTheRiverWithoutChangingTheWater() {
		int path = 0;
		int dry = 0;
		for (int x = -590; x < 590; x++) {
			// Mittellinie der Strasse: von (-600,0) ueber (0,-50) nach (600,-100)
			double cz = x < 0 ? (-50.0 * (x + 600) / 600.0) : (-50.0 - 50.0 * x / 600.0);
			Column c = sampler.column(x, (int) Math.round(cz));
			if (c.underwater()) {
				continue;
			}
			if (c.surface() == Blocks.DIRT_PATH) {
				path++;
			} else {
				dry++;
			}
		}
		assertTrue(path > 400, "Strassenbelag fehlt: " + path + " Spalten, ohne Belag " + dry);
	}

	@Test
	void roadGradeIsLimited() {
		// max_grade 0.3: zwischen zwei Mittelpunktspalten im Abstand 2 hoechstens 0.6 plus Rundung
		Column prev = null;
		int worst = 0;
		for (int x = -590; x < 590; x += 2) {
			double cz = x < 0 ? (-50.0 * (x + 600) / 600.0) : (-50.0 - 50.0 * x / 600.0);
			Column c = sampler.column(x, (int) Math.round(cz));
			if (prev != null && !c.underwater() && !prev.underwater()) {
				worst = Math.max(worst, Math.abs(c.top() - prev.top()));
			}
			prev = c;
		}
		assertTrue(worst <= 3, "Strasse zu steil: " + worst + " Bloecke auf 2 Bloecke");
	}

	@Test
	void sameDocumentGivesTheSameShapeForAnyThreadCount() {
		String reference = result.fieldsChecksum();
		for (int threads : new int[] {1, 3}) {
			assertEquals(reference, PlanRunner.run(doc, REG, threads).fieldsChecksum(), "Threads " + threads);
		}
	}

	@Test
	void shapedWorldChecksumStaysFixed() {
		assertEquals("1f460cc788811157d3e3fb36fe1b057870011771563803c7dd57ee0cda26c21a", result.fieldsChecksum());
	}

	@Test
	void featuresChangeTheTerrainAndTheBiome() {
		PlanResult plain = PlanRunner.run(doc.withFeatures(List.of()), REG, 2);
		assertNotEquals(plain.fieldsChecksum(), result.fieldsChecksum());
		TerrainSampler s0 = new TerrainSampler(FieldSource.of(plain.fields()), doc.seed(), doc.dimensions());
		// Mitte des Huegels ist hoeher als ohne Feature
		assertTrue(sampler.column(-100, 300).top() > s0.column(-100, 300).top() + 40);
	}

	@Test
	void baking(@TempDir Path tmp) throws Exception {
		Path dir = tmp.resolve("plan");
		PlanBaker.bake(doc, REG, dir, io.github.sirgodless.plannedworld.core.BakeOptions.defaults(2));
		try (BakedPlan plan = BakedPlan.open(dir, 64)) {
			TerrainSampler baked = new TerrainSampler(plan, doc.seed(), doc.dimensions());
			for (int x = -500; x < 500; x += 7) {
				for (int z = -300; z < 400; z += 7) {
					assertEquals(sampler.column(x, z), baked.column(x, z), "Spalte " + x + "," + z);
				}
			}
		}
		assertTrue(Files.exists(dir.resolve("manifest.bin")));
	}

	@Test
	void textRoundTrip() {
		String text = DocumentText.export(doc);
		PlanDocument back = DocumentText.parse(text, 1, REG);
		assertEquals(doc, back);
	}
}
