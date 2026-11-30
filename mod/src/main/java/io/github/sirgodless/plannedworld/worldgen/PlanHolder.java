package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.planner.HeightRaster;
import io.github.sirgodless.plannedworld.planner.SpikeHeightMaps;

/**
 * SPIKE 1: Platzhalter, der dem Sampler die Testkarte liefert.
 *
 * <p>Offene Frage fuer den echten Plan: Der Knoten wird aus JSON gelesen und kennt weder Seed noch Welt.
 * Wie der Sampler den richtigen Plan findet, ist Teil von Spike 1 und wird hier noch nicht geloest.
 * Die Testkarte ist fest (Seed 12345), damit der Selbsttest sie unabhaengig nachrechnen kann.
 */
public final class PlanHolder {

	public static final long TEST_SEED = 12345L;

	private static final HeightRaster TEST_RASTER = SpikeHeightMaps.valueNoise(TEST_SEED, 256, 8, 75f, 50f, 5);

	private PlanHolder() {
	}

	public static HeightRaster raster() {
		return TEST_RASTER;
	}
}
