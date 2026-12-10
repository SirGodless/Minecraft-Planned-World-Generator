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

/** Tests of the landform field and its effect on the base height (milestone 9b). */
class LandformTest {

	static final ExtensionRegistry REG = ExtensionRegistry.of(List.of(new BaseExtension()));

	static final String CONTINENT = """
			world size=8192 seed=5
			feature c1 plannedworld:continent
			  area
			  v -3500 -3500
			  v 3500 -3500
			  v 3500 3500
			  v -3500 3500
			""";

	static String square(String id, String type, String param, int centreX, int centreZ, int half) {
		return "feature " + id + " " + type + "\n  param " + param + "\n  area\n"
				+ "  v " + (centreX - half) + " " + (centreZ - half) + "\n"
				+ "  v " + (centreX + half) + " " + (centreZ - half) + "\n"
				+ "  v " + (centreX + half) + " " + (centreZ + half) + "\n"
				+ "  v " + (centreX - half) + " " + (centreZ + half) + "\n";
	}

	static PlanResult run(String text, int threads) {
		PlanDocument d = DocumentText.parse(text, 1, REG);
		return PlanRunner.run(d, REG, threads);
	}

	static final String WORLD = CONTINENT
			+ square("m1", "plannedworld:mountains", "height=400", -1800, -1800, 700)
			+ square("p1", "plannedworld:plateau", "height=100", 1800, -1800, 700)
			+ square("w1", "plannedworld:water_area", "depth=30", 0, 1800, 700);

	@Test
	void theClassFieldHoldsTheLandformOfTheCell() {
		FieldGrid cls = run(WORLD, 2).fields().get(StandardFields.LANDFORM);
		assertEquals(StandardFields.LANDFORM_MOUNTAINS, (int) cls.nearest(-1800, -1800));
		assertEquals(StandardFields.LANDFORM_PLATEAU, (int) cls.nearest(1800, -1800));
		assertEquals(StandardFields.LANDFORM_WATER, (int) cls.nearest(0, 1800));
		assertEquals(StandardFields.LANDFORM_PLAIN, (int) cls.nearest(-1800, 1800));
		assertEquals(StandardFields.LANDFORM_PLAIN, (int) cls.nearest(1800, 1800));
	}

	@Test
	void withoutLandformsTheHeightIsTheBaseHeight() {
		PlanResult plain = run(CONTINENT, 2);
		FieldGrid lh = plain.fields().get(StandardFields.LANDFORM_HEIGHT);
		for (int cz = 0; cz < lh.cellsPerSide(); cz++) {
			for (int cx = 0; cx < lh.cellsPerSide(); cx++) {
				assertEquals(0, lh.get(cx, cz), 0, "cell " + cx + "," + cz);
			}
		}
	}

	@Test
	void mountainsAndPlateauRaiseTheLandAndTheWaterAreaDigsIt() {
		FieldGrid with = run(WORLD, 2).fields().get(StandardFields.HEIGHT);
		FieldGrid base = run(CONTINENT, 2).fields().get(StandardFields.HEIGHT);
		double sea = 63;
		assertTrue(with.sample(-1800, -1800) > base.sample(-1800, -1800) + 40, "mountains " + with.sample(-1800, -1800));
		// The plateau has no ridge shape: close to its height at the middle
		double plateau = with.sample(1800, -1800) - base.sample(1800, -1800);
		assertTrue(plateau > 80 && plateau <= 101, "plateau " + plateau);
		assertTrue(with.sample(0, 1800) < sea - 5, "water area " + with.sample(0, 1800));
		// Far from every landform nothing changes
		assertEquals(base.sample(-1800, 1800), with.sample(-1800, 1800), 0.5);
	}

	@Test
	void theEdgeOfALandformIsARampNotAStep() {
		FieldGrid lh = run(WORLD, 2).fields().get(StandardFields.LANDFORM_HEIGHT);
		// Row through the plateau (the mountains on the other side are left out, their ridges are steeper). The plateau is 1400 blocks wide with a height of 100: the neighbouring cells differ by a fraction of it
		double max = 0;
		for (int cx = lh.cellsPerSide() / 2; cx + 1 < lh.cellsPerSide(); cx++) {
			int cz = lh.cellsPerSide() / 2 - 56;
			max = Math.max(max, Math.abs(lh.get(cx + 1, cz) - lh.get(cx, cz)));
		}
		assertTrue(max < 20, "largest step " + max);
	}

	@Test
	void landformsDoNotFloatIntoTheSea() {
		// A mountain range that reaches over the coast: at the coast and out at sea the extra height fades out
		String text = CONTINENT + square("m1", "plannedworld:mountains", "height=400", 3500, 0, 1200);
		PlanResult r = run(text, 2);
		FieldGrid lh = r.fields().get(StandardFields.LANDFORM_HEIGHT);
		assertTrue(lh.sample(3500 - 30, 0) < 0.15 * 400 * 1.5, "at the coast " + lh.sample(3500 - 30, 0));
		assertTrue(lh.sample(3500 + 400, 0) < lh.sample(3500 - 600, 0));
	}

	@Test
	void theThreadCountDoesNotChangeTheLandformFields() {
		PlanResult one = run(WORLD, 1);
		PlanResult many = run(WORLD, 4);
		assertEquals(one.fieldsChecksum(), many.fieldsChecksum());
	}

	@Test
	void theExamplePlanOfTheDocumentationBehavesAsDescribed() throws Exception {
		PlanDocument example = DocumentText.parse(Files.readString(Path.of("..", "docs", "example-landforms.txt")), 1, REG);
		List<Message> validation = DocumentValidator.validate(example, REG);
		assertTrue(validation.isEmpty(), validation.toString());
		PlanResult r = PlanRunner.run(example, REG, 2);
		assertTrue(r.messages().stream().noneMatch(m -> m.severity() == Message.Severity.ERROR), r.messages().toString());
		FieldGrid cls = r.fields().get(StandardFields.LANDFORM);
		assertEquals(StandardFields.LANDFORM_MOUNTAINS, (int) cls.nearest(-1800, -1800));
		assertEquals(StandardFields.LANDFORM_PLATEAU, (int) cls.nearest(1800, -1800));
		assertEquals(StandardFields.LANDFORM_WATER, (int) cls.nearest(0, 1800));
		assertTrue(r.fields().get(StandardFields.HEIGHT).sample(0, 1800) < 58);
	}
}
