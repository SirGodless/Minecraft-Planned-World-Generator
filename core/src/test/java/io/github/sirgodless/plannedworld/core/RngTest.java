package io.github.sirgodless.plannedworld.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RngTest {

	@Test
	void referenceValuesStayFixed() {
		// Diese Werte duerfen sich nie aendern: sie legen die Welt fest. Unabhaengig in Python nachgerechnet.
		assertEquals(REF_HASH, Hash64.of("village-1"));
		SplitMixRng r = SplitMixRng.forFeature(12345L, "village-1");
		assertEquals(REF_L1, r.nextLong());
		assertEquals(REF_L2, r.nextLong());
		assertEquals(REF_D, SplitMixRng.forStage(12345L, "plannedworld:base_fields").nextDouble());
	}

	@Test
	void streamDependsOnlyOnSeedAndFeatureId() {
		long a = SplitMixRng.forFeature(1, "x").nextLong();
		assertEquals(a, SplitMixRng.forFeature(1, "x").nextLong());
		assertNotEquals(a, SplitMixRng.forFeature(2, "x").nextLong());
		assertNotEquals(a, SplitMixRng.forFeature(1, "y").nextLong());
		// Stufen- und Feature-Strom sind getrennt, auch bei gleichem Namen
		assertNotEquals(SplitMixRng.forFeature(1, "x").nextLong(), SplitMixRng.forStage(1, "x").nextLong());
	}

	@Test
	void doublesAreInUnitIntervalAndIntsInRange() {
		SplitMixRng r = new SplitMixRng(99);
		for (int i = 0; i < 10000; i++) {
			double d = r.nextDouble();
			assertTrue(d >= 0 && d < 1);
			int n = r.nextInt(7);
			assertTrue(n >= 0 && n < 7);
		}
	}

	private static final long REF_HASH = -3071678470730323700L;
	private static final long REF_L1 = 3458769335970201260L;
	private static final long REF_L2 = -9006741802720655617L;
	private static final double REF_D = 0.8738948065029205;
}
