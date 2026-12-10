package io.github.sirgodless.plannedworld.core.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.document.DocumentValidator;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests of the continents: coast distance and the base height that follows from it (milestone 8a). */
class ContinentTest {

	static final ExtensionRegistry REG = ExtensionRegistry.of(List.of(new BaseExtension()));

	/** Concave "U": the bay opens upwards (towards negative z). */
	static final String U_SHAPE = """
			world size=8192 seed=5
			feature c1 plannedworld:continent
			  area
			  v -2000 -1000
			  v -800 -1000
			  v -800 400
			  v 800 400
			  v 800 -1000
			  v 2000 -1000
			  v 2000 1800
			  v -2000 1800
			""";

	static PlanResult run(String text) {
		PlanDocument d = DocumentText.parse(text, 1, REG);
		return PlanRunner.run(d, REG, 2);
	}

	/** Distance to the nearest edge by brute force. */
	static double edgeDistance(double[][] ring, double x, double z) {
		double best = Double.MAX_VALUE;
		for (int i = 0, j = ring.length - 1; i < ring.length; j = i++) {
			double ax = ring[j][0], az = ring[j][1], bx = ring[i][0], bz = ring[i][1];
			double dx = bx - ax, dz = bz - az;
			double t = Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz)));
			best = Math.min(best, Math.hypot(x - (ax + t * dx), z - (az + t * dz)));
		}
		return best;
	}

	@Test
	void coastDistanceMatchesTheBruteForceDistanceWithSign() {
		PlanResult r = run(U_SHAPE);
		FieldGrid coast = r.fields().get(StandardFields.COAST_DISTANCE);
		double[][] ring = {{-2000, -1000}, {-800, -1000}, {-800, 400}, {800, 400}, {800, -1000}, {2000, -1000}, {2000, 1800}, {-2000, 1800}};
		int half = 4096;
		int cell = coast.cellBlocks();
		int checked = 0;
		for (int cz = 0; cz < coast.cellsPerSide(); cz += 3) {
			for (int cx = 0; cx < coast.cellsPerSide(); cx += 3) {
				double x = -half + (cx + 0.5) * cell;
				double z = -half + (cz + 0.5) * cell;
				boolean inside = x > -800 && x < 800 ? z > 400 && z < 1800 : x > -2000 && x < 2000 && z > -1000 && z < 1800;
				double d = Math.min(edgeDistance(ring, x, z), StandardFields.COAST_RANGE);
				assertEquals(inside ? d : -d, coast.get(cx, cz), 1e-3, "cell " + cx + "," + cz);
				checked++;
			}
		}
		assertTrue(checked > 5000);
	}

	@Test
	void heightFollowsTheCoastProfile() {
		PlanResult r = run(U_SHAPE);
		FieldGrid h = r.fields().get(StandardFields.HEIGHT);
		double sea = 63;
		// Inland: a plain, a few blocks above sea level
		double inland = h.sample(0, 1400);
		assertTrue(inland > sea + 4 && inland < sea + 20, "inland " + inland);
		// At the coast: just above sea level
		double coast = h.sample(0, 400 + 8);
		assertTrue(coast > sea && coast < sea + 5, "coast " + coast);
		// In the bay and far out: below the water, the sea floor at the shelf edge
		assertTrue(h.sample(0, 400 - 20) < sea, "bay");
		assertEquals(sea - 60, h.sample(3900, -3900), 0.01);
		// Descent is monotonic from the coast out to the shelf (south coast at z = 1800)
		double last = Double.MAX_VALUE;
		for (int dz = 0; dz <= 700; dz += 20) {
			double v = h.sample(0, 1800 + dz);
			assertTrue(v <= last + 1e-9, "monotonic at " + dz);
			last = v;
		}
	}

	@Test
	void withoutContinentTheWorldBorderIsDeepSea() {
		PlanResult r = run("world size=4096 seed=3\n");
		FieldGrid h = r.fields().get(StandardFields.HEIGHT);
		FieldGrid coast = r.fields().get(StandardFields.COAST_DISTANCE);
		assertTrue(coast.sample(0, 0) > 0, "middle is land");
		assertTrue(coast.sample(2040, 0) < 0, "border is sea");
		assertEquals(63 - 60, h.sample(2040, 0) - 0, 3.5, "border " + h.sample(2040, 0));
		assertTrue(h.sample(0, 0) > 63, "land in the middle");
	}

	@Test
	void aSelfIntersectingCoastIsWarnedAbout() {
		String bowTie = """
				world size=8192 seed=5
				feature c1 plannedworld:continent
				  area
				  v -1000 -1000
				  v 1000 1000
				  v 1000 -1000
				  v -1000 1000
				""";
		List<Message> bad = DocumentValidator.validate(DocumentText.parse(bowTie, 1, REG), REG);
		assertTrue(bad.stream().anyMatch(m -> m.text().key().equals("validation.polygon_self_intersects")), bad.toString());
		List<Message> ok = DocumentValidator.validate(DocumentText.parse(U_SHAPE, 1, REG), REG);
		assertTrue(ok.stream().noneMatch(m -> m.text().key().equals("validation.polygon_self_intersects")), ok.toString());
	}

	@Test
	void theExamplePlanOfTheDocumentationBehavesAsDescribed() throws Exception {
		PlanDocument example = DocumentText.parse(Files.readString(Path.of("..", "docs", "example-continent.txt")), 1, REG);
		List<Message> validation = DocumentValidator.validate(example, REG);
		assertTrue(validation.isEmpty(), validation.toString());
		PlanResult r = PlanRunner.run(example, REG, 2);
		for (String id : List.of("mainland", "lake1", "hill1", "v1")) {
			assertTrue(r.resolved().byId(id).orElseThrow().active(), id);
		}
		assertTrue(r.messages().stream().noneMatch(m -> m.severity() == Message.Severity.ERROR), r.messages().toString());
		FieldGrid coast = r.fields().get(StandardFields.COAST_DISTANCE);
		assertTrue(coast.sample(1900, -1200) > 500, "the village lies inland");
		assertTrue(coast.sample(-7000, 7000) < 0, "the far corner is sea");
	}

	@Test
	void sameSeedGivesSameFields() {
		PlanResult a = run(U_SHAPE);
		PlanResult b = run(U_SHAPE);
		assertEquals(a.fields().get(StandardFields.HEIGHT).sample(123, 456), b.fields().get(StandardFields.HEIGHT).sample(123, 456), 0);
	}
}
