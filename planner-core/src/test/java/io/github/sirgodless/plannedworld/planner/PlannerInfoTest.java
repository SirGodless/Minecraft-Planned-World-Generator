package io.github.sirgodless.plannedworld.planner;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlannerInfoTest {

	@Test
	void planFormatVersionIsPositive() {
		assertTrue(PlannerInfo.PLAN_FORMAT_VERSION >= 1);
	}
}
