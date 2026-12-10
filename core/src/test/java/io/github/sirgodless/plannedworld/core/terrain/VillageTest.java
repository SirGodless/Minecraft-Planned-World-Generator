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
import io.github.sirgodless.plannedworld.api.model.Plot;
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
	 * The village {@code v1} lies near the lake, so its condition holds. The smith is a hand-placed child and needs a market
	 * that the core creates. {@code far} lies far from any water and is generated: it does not exist, and neither does its
	 * smith. {@code tiny} wants a body of water of one square kilometer within 400 blocks: the lake is too small.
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
			feature v1/smithy plannedworld:smith in=v1
			  at 30 40
			feature far plannedworld:village generated=gen
			  param radius=60
			  at 500 -400
			  condition plannedworld:near_water max_distance=60
			feature far/smithy plannedworld:smith in=far generated=gen
			  at 20 20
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

	static ResolvedFeature feature(String id) {
		return result.resolved().byId(id).orElseThrow(() -> new AssertionError("Feature missing: " + id));
	}

	@Test
	void theVillageNearTheLakeExistsAndItsSmithGetsAMarket() {
		assertTrue(feature("v1").active());
		assertTrue(feature("v1/smithy").active());
		ResolvedFeature market = feature("v1/market");
		assertTrue(market.created());
		assertTrue(market.active());
		assertEquals("v1", market.placed().parentId());
		Plot plot = market.plot().orElseThrow();
		assertEquals("center", plot.kind());
		// "center": the market lies in the middle of the village
		assertTrue(Math.hypot(plot.x() - 200, plot.z()) < 30, plot.toString());
		assertTrue(result.messages().stream().noneMatch(m -> m.severity() != Message.Severity.NOT_GENERATED), result.messages().toString());
	}

	@Test
	void villagesThatFailTheirConditionsAreNotGeneratedWithTheirParts() {
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature("far").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature("far/smithy").status());
		assertTrue(result.resolved().byId("far/market").isEmpty(), "No market is created for a village that does not exist");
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
			Plot p = feature(id).plot().orElseThrow();
			int top = -1;
			int cobble = 0;
			int checked = 0;
			for (int x = (int) Math.floor(p.x() - p.radius()); x <= p.x() + p.radius(); x++) {
				for (int z = (int) Math.floor(p.z() - p.radius()); z <= p.z() + p.radius(); z++) {
					double d = Math.hypot(x + 0.5 - p.x(), z + 0.5 - p.z());
					if (d > p.radius() * 0.8) {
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
		List<Plot> plots = List.of(feature("v1/market").plot().orElseThrow(), feature("v1/smithy").plot().orElseThrow());
		int same = 0;
		int changed = 0;
		for (int x = 100; x <= 300; x++) {
			for (int z = -100; z <= 100; z++) {
				boolean near = false;
				for (Plot p : plots) {
					near |= Math.hypot(x - p.x(), z - p.z()) < p.radius() + 30;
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
		for (Plot p : plots) {
			for (int k = 0; k < 20; k++) {
				changed += s0.column((int) p.x() + k - 10, (int) p.z()).top() != sampler.column((int) p.x() + k - 10, (int) p.z()).top() ? 1 : 0;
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
			Plot p = feature("v1/market").plot().orElseThrow();
			for (int k = -8; k <= 8; k += 2) {
				assertEquals(sampler.column((int) p.x() + k, (int) p.z()).top(), baked.column((int) p.x() + k, (int) p.z()).top());
				assertEquals(sampler.column((int) p.x() + k, (int) p.z()).surface(), baked.column((int) p.x() + k, (int) p.z()).surface());
			}
			assertEquals(result.fieldsChecksum(), plan.fieldsChecksum());
			// The resolution is stored with the plan: statuses, created features, plots and messages
			BakedPlan.Resolution stored = plan.resolved(REG).orElseThrow();
			assertEquals(result.resolved().document(), stored.plan().document());
			assertEquals(result.resolved().all().size(), stored.plan().all().size());
			for (ResolvedFeature f : result.resolved().all()) {
				ResolvedFeature g = stored.plan().byId(f.placed().feature().id()).orElseThrow();
				assertEquals(f.status(), g.status());
				assertEquals(f.created(), g.created());
				assertEquals(f.plot(), g.plot());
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
		assertEquals("7928c4730f8e2a013be2a8559c24211f22e9cf9fcc24dc0a6214e13a4f30ab1b", result.fieldsChecksum());
	}

	@Test
	void theSmithExampleOnTheTextFormatIsReadableAfterExport() {
		String exported = DocumentText.export(result.resolved().document());
		assertTrue(exported.contains("feature v1/market plannedworld:market in=v1 generated=plannedworld:needs"), exported);
		// The resolved document can be read again and resolves to the same result
		PlanDocument again = DocumentText.parse(exported, 1, REG);
		PlanResult r2 = PlanRunner.run(again, REG, 2);
		assertEquals(feature("v1/market").plot().orElseThrow().x(), r2.resolved().byId("v1/market").orElseThrow().plot().orElseThrow().x(), 1e-9);
		assertTrue(r2.resolved().byId("v1/market").orElseThrow().active());
		assertEquals(result.fieldsChecksum(), r2.fieldsChecksum());
		assertTrue(((Geometry.PointGeom) feature("v1/market").placed().geometry()).x() > 0);
	}

	@Test
	void theExamplePlanOfTheDocumentationBehavesAsDescribed() throws Exception {
		Path file = Path.of("..", "docs", "example-village.txt");
		PlanDocument example = DocumentText.parse(Files.readString(file), 1, REG);
		PlanResult r = PlanRunner.run(example, REG, 2);
		assertTrue(r.resolved().byId("v1").orElseThrow().active());
		assertTrue(r.resolved().byId("v1/smithy").orElseThrow().active());
		ResolvedFeature market = r.resolved().byId("v1/market").orElseThrow();
		assertTrue(market.created() && market.active());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, r.resolved().byId("v2").orElseThrow().status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, r.resolved().byId("v2/smithy").orElseThrow().status());
		assertTrue(r.resolved().byId("v2/market").isEmpty());
		assertTrue(r.messages().stream().noneMatch(m -> m.severity() == Message.Severity.ERROR), r.messages().toString());
	}
}
