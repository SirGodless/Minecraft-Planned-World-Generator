package io.github.sirgodless.plannedworld.planner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ColumnSamplerTest {

	private static Plan plan;
	private static ColumnSampler sampler;

	@BeforeAll
	static void build() {
		plan = Planner.plan(PlanConfig.defaults(5L, 8192).withGridSize(256).withSettlementSpacing(640.0));
		sampler = new ColumnSampler(plan);
	}

	@Test
	void riverCentersAreFilledWithWaterAboveTheBed() {
		int[] out = new int[3];
		int checked = 0;
		for (Plan.River r : plan.rivers()) {
			for (int i = 0; i < r.x().length; i += 3) {
				sampler.sample(r.x()[i], r.z()[i], out);
				if (plan.heightAt(r.x()[i], r.z()[i]) < plan.config().seaLevel()) {
					continue;
				}
				checked++;
				assertTrue(out[1] != ColumnSampler.NO_WATER, "Flussmitte ohne Wasser");
				assertTrue(out[0] < out[1] - 1, "Flussgrund muss unter dem Wasser liegen");
				assertTrue(Math.abs(out[1] - r.waterLevel()[i]) <= 1.0, "Wasserstand weicht vom Plan ab");
			}
		}
		assertTrue(checked > 20, "zu wenige Flusspunkte geprueft: " + checked);
	}

	@Test
	void oceanColumnsHaveSeaLevelWaterAndLandColumnsAreDryAboveIt() {
		int[] out = new int[3];
		int ocean = 0;
		int dryLand = 0;
		int step = 97;
		for (int z = 0; z < 8192; z += step) {
			for (int x = 0; x < 8192; x += step) {
				sampler.sample(x, z, out);
				if (plan.heightAt(x, z) < plan.config().seaLevel() - 2) {
					ocean++;
					assertTrue(out[1] >= plan.config().seaLevel(), "Meeresspalte ohne Wasser");
				} else if (plan.heightAt(x, z) > plan.config().seaLevel() + 30 && plan.flagsCell((int) (x / plan.cellSizeBlocks()), (int) (z / plan.cellSizeBlocks())) == 0) {
					if (out[1] == ColumnSampler.NO_WATER) {
						dryLand++;
					}
				}
			}
		}
		assertTrue(ocean > 100 && dryLand > 100, "ocean " + ocean + ", land " + dryLand);
	}

	@Test
	void sameQuestionGivesSameAnswer() {
		int[] a = new int[3];
		int[] b = new int[3];
		for (int i = 0; i < 500; i++) {
			double x = (i * 7919.0) % 8192;
			double z = (i * 104729.0) % 8192;
			sampler.sample(x, z, a);
			sampler.sample(x, z, b);
			assertEquals(a[0], b[0]);
			assertEquals(a[1], b[1]);
		}
	}
}
