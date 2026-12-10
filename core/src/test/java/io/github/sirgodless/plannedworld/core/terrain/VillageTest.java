package io.github.sirgodless.plannedworld.core.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.bake.BakedPlan;
import io.github.sirgodless.plannedworld.core.bake.PlanBaker;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The smith example with real terrain (milestone 4): village, conditions on water, dependency, plots in the terrain. */
class VillageTest {

	/**
	 * The village {@code v1} lies near the lake, so its condition holds. Market and smith stand in hand-placed plots; the smith
	 * needs the market. {@code far} lies far from any water and is generated: it does not exist, and neither do its plots and
	 * its smith. {@code tiny} wants a body of water of one square kilometer within 400 blocks: the lake is too small.
	 */
	static final String PLAN = """
			world size=4096 seed=11
			feature l1 plannedworld:lake
			  param radius=40
			  at 50 0
			feature v1 plannedworld:village
			  param radius=90
			  at 200 0
			  condition plannedworld:near_water max_distance=200
			feature v1/market_plot plannedworld:market_plot in=v1
			  circle 200 0 r=9
			feature v1/market plannedworld:market in=v1/market_plot
			  at 0 0
			feature v1/smith_plot plannedworld:smith_plot in=v1
			  circle 230 40 r=6
			feature v1/smithy plannedworld:smith in=v1/smith_plot
			  at 0 0
			feature far plannedworld:village generated=gen
			  param radius=60
			  at 500 -400
			  condition plannedworld:near_water max_distance=60
			feature far/smith_plot plannedworld:smith_plot in=far generated=gen
			  circle 520 -380 r=6
			feature far/smithy plannedworld:smith in=far/smith_plot generated=gen
			  at 0 0
			feature tiny plannedworld:village generated=gen
			  param radius=60
			  at 300 300
			  condition plannedworld:near_water max_distance=400 min_area=1000000
			""";

	static final ExtensionRegistry REG = ExtensionRegistry.of(List.of(new BaseExtension()));
	static PlanDocument doc;
	static PlanResult result;
	static TerrainSampler sampler;

	@BeforeAll
	static void run() {
		doc = DocumentText.parse(PLAN, 1, REG);
		result = PlanRunner.run(doc, REG, 2);
		sampler = new TerrainSampler(FieldSource.of(result.fields()), doc.seed(), doc.dimensions());
	}

	/** The circle of the plot that the feature stands in: {@code x, z, radius}. */
	static double[] plotOf(String id) {
		ResolvedFeature plot = feature(feature(id).placed().parentId());
		PlotShape.Circle c = (PlotShape.Circle) ((Geometry.Polygon) plot.placed().geometry()).shape();
		return new double[] {c.x(), c.z(), c.radius()};
	}

	static ResolvedFeature feature(String id) {
		return result.resolved().byId(id).orElseThrow(() -> new AssertionError("Feature missing: " + id));
	}

	@Test
	void theVillageNearTheLakeExistsWithMarketAndSmith() {
		assertTrue(feature("v1").active());
		assertTrue(feature("v1/market_plot").active());
		assertTrue(feature("v1/market").active());
		assertTrue(feature("v1/smithy").active());
		assertEquals("v1/market_plot", feature("v1/market").placed().parentId());
		assertTrue(result.messages().stream().noneMatch(m -> m.severity() != Message.Severity.NOT_GENERATED), result.messages().toString());
	}

	@Test
	void villagesThatFailTheirConditionsAreNotGeneratedWithTheirParts() {
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature("far").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature("far/smithy").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature("far/smith_plot").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature("tiny").status());
		List<String> keys = result.messages().stream().filter(m -> "far".equals(m.featureId())).map(m -> m.text().key()).toList();
		assertEquals(List.of("resolve.not_generated"), keys);
		Message m = result.messages().stream().filter(x -> "far".equals(x.featureId())).findFirst().orElseThrow();
		assertTrue(m.text().args().contains("condition.near_water.failed"), m.text().toString());
	}

	@Test
	void theWaterBodiesAreMeasured() {
		var area = result.fields().get(StandardFields.WATER_BODY_AREA);
		double lake = area.nearest(50, 0);
		// The lake has a radius of 40 blocks with an irregular edge: roughly 5000 square blocks
		assertTrue(lake > 3000 && lake < 9000, "Area " + lake);
		assertEquals(0, area.nearest(500, -400), 0);
	}

	@Test
	void theTerrainUnderThePlotsIsFlatAndMarked() {
		for (String id : List.of("v1/market", "v1/smithy")) {
			double[] p = plotOf(id);
			int top = -1;
			int cobble = 0;
			int checked = 0;
			for (int x = (int) Math.floor(p[0] - p[2]); x <= p[0] + p[2]; x++) {
				for (int z = (int) Math.floor(p[1] - p[2]); z <= p[1] + p[2]; z++) {
					double d = Math.hypot(x + 0.5 - p[0], z + 0.5 - p[1]);
					if (d > p[2] * 0.8) {
						continue;
					}
					Column c = sampler.column(x, z);
					assertFalse(c.underwater(), id + " is under water at " + x + "," + z);
					if (top < 0) {
						top = c.top();
					}
					assertEquals(top, c.top(), id + " is not flat at " + x + "," + z);
					checked++;
					if (c.surface() == (id.endsWith("market") ? Blocks.COBBLESTONE : Blocks.GRAVEL)) {
						cobble++;
					}
				}
			}
			assertTrue(checked > 50, id);
			assertEquals(checked, cobble, id + " has the wrong surface");
		}
	}

	@Test
	void farFromThePlotsTheTerrainIsUnchanged() {
		PlanResult plain = PlanRunner.run(DocumentText.parse(PLAN.replaceAll("(?s)feature v1 .*?feature far ", "feature far "), 1, REG), REG, 2);
		TerrainSampler s0 = new TerrainSampler(FieldSource.of(plain.fields()), doc.seed(), doc.dimensions());
		assertTrue(plain.resolved().byId("v1").isEmpty());
		List<double[]> plots = List.of(plotOf("v1/market"), plotOf("v1/smithy"));
		int same = 0;
		int changed = 0;
		for (int x = 100; x <= 300; x++) {
			for (int z = -100; z <= 100; z++) {
				boolean near = false;
				for (double[] p : plots) {
					near |= Math.hypot(x - p[0], z - p[1]) < p[2] + 30;
				}
				if (near || Math.hypot(x - 50, z) < 80) {
					continue;
				}
				assertEquals(s0.column(x, z).top(), sampler.column(x, z).top(), "Terrain changed at " + x + "," + z);
				same++;
			}
		}
		assertTrue(same > 10000);
		// Under the plots the terrain differs
		for (double[] p : plots) {
			for (int k = 0; k < 20; k++) {
				changed += s0.column((int) p[0] + k - 10, (int) p[1]).top() != sampler.column((int) p[0] + k - 10, (int) p[1]).top() ? 1 : 0;
			}
		}
		assertTrue(changed > 0);
	}

	@Test
	void theResultIsTheSameForAnyThreadCount() {
		String reference = result.fieldsChecksum();
		assertEquals(reference, PlanRunner.run(doc, REG, 1).fieldsChecksum());
		assertEquals(reference, PlanRunner.run(doc, REG, 8).fieldsChecksum());
		assertNotEquals(reference, PlanRunner.run(doc.withFeatures(List.of()), REG, 2).fieldsChecksum());
	}

	@Test
	void theVillageSurvivesBakingAndTheTextFormat(@TempDir Path dir) throws Exception {
		assertEquals(doc, DocumentText.parse(DocumentText.export(doc), 1, REG));
		PlanBaker.bake(doc, REG, dir.resolve("plan"), io.github.sirgodless.plannedworld.core.bake.BakeOptions.defaults(2));
		try (BakedPlan plan = BakedPlan.open(dir.resolve("plan"), 64)) {
			TerrainSampler baked = new TerrainSampler(plan, doc.seed(), doc.dimensions());
			double[] p = plotOf("v1/market");
			for (int k = -8; k <= 8; k += 2) {
				assertEquals(sampler.column((int) p[0] + k, (int) p[1]).top(), baked.column((int) p[0] + k, (int) p[1]).top());
				assertEquals(sampler.column((int) p[0] + k, (int) p[1]).surface(), baked.column((int) p[0] + k, (int) p[1]).surface());
			}
			assertEquals(result.fieldsChecksum(), plan.fieldsChecksum());
			// The resolution is stored with the plan: statuses, weights and messages
			BakedPlan.Resolution stored = plan.resolved(REG).orElseThrow();
			assertEquals(result.resolved().document(), stored.plan().document());
			assertEquals(result.resolved().all().size(), stored.plan().all().size());
			for (ResolvedFeature f : result.resolved().all()) {
				ResolvedFeature g = stored.plan().byId(f.placed().feature().id()).orElseThrow();
				assertEquals(f.status(), g.status());
				assertEquals(f.weight(), g.weight(), 0);
				assertEquals(f.placed().geometry(), g.placed().geometry());
			}
			assertEquals(result.messages(), stored.messages());
			Files.delete(dir.resolve("plan").resolve("resolved.bin"));
			assertTrue(plan.resolved(REG).isEmpty(), "Plans without the file stay readable");
		}
		assertTrue(Files.exists(dir.resolve("plan")));
	}

	@Test
	void aVillageReferenceChecksumStaysFixed() {
		assertEquals("b826472b576ba84a82b3127e39bb4a0efcf650575e320637437a0e9b50537c21", result.fieldsChecksum());
	}

	@Test
	void thePlotsOfTheVillageAreReadableAfterExport() {
		String exported = DocumentText.export(result.resolved().document());
		assertTrue(exported.contains("feature v1/market_plot plannedworld:market_plot in=v1"), exported);
		assertTrue(exported.contains("circle 200 0 r=9"), exported);
		// The exported document can be read again and resolves to the same result
		PlanDocument again = DocumentText.parse(exported, 1, REG);
		PlanResult r2 = PlanRunner.run(again, REG, 2);
		assertTrue(r2.resolved().byId("v1/market").orElseThrow().active());
		assertEquals(result.fieldsChecksum(), r2.fieldsChecksum());
	}

	@Test
	void theExamplePlanOfTheDocumentationBehavesAsDescribed() throws Exception {
		Path file = Path.of("..", "docs", "example-village.txt");
		PlanDocument example = DocumentText.parse(Files.readString(file), 1, REG);
		PlanResult r = PlanRunner.run(example, REG, 2);
		assertTrue(r.resolved().byId("v1").orElseThrow().active());
		assertTrue(r.resolved().byId("v1/smithy").orElseThrow().active());
		assertTrue(r.resolved().byId("v1/market").orElseThrow().active());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, r.resolved().byId("v2").orElseThrow().status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, r.resolved().byId("v2/smithy").orElseThrow().status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, r.resolved().byId("v2/market").orElseThrow().status());
		assertTrue(r.messages().stream().noneMatch(m -> m.severity() == Message.Severity.ERROR), r.messages().toString());
	}
}
