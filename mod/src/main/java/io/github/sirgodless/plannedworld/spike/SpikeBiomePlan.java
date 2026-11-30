package io.github.sirgodless.plannedworld.spike;

import io.github.sirgodless.plannedworld.worldgen.PlanHolder;

/**
 * SPIKE 2: Testplan fuer Biome. Fluesse, Suempfe und Trockengebiete haengen am Plan, nicht am Klimarauschen.
 *
 * <p>Prioritaet: Ozean (Gelaende unter dem Meeresspiegel), Fluss (10 Bloecke breites Band), Sumpf (20 Bloecke um den Fluss),
 * Wueste (trockene Region aus dem Wasserplan), sonst Ebene.
 */
public final class SpikeBiomePlan {

	public enum Category { OCEAN, RIVER, SWAMP, DESERT, PLAINS }

	private static final int SEA_LEVEL = 63;

	private SpikeBiomePlan() {
	}

	/** Abstand zur Flussachse z = 0.5 * x - 20 in Bloecken. */
	static double distanceToRiverAxis(int x, int z) {
		return Math.abs(z - 0.5 * x + 20.0) / Math.sqrt(1.0 + 0.25);
	}

	public static Category categoryAt(int blockX, int blockZ) {
		float height = PlanHolder.raster().sample(blockX, blockZ);
		double river = distanceToRiverAxis(blockX, blockZ);
		if (height < SEA_LEVEL - 2) {
			return Category.OCEAN;
		}
		if (river < 5.0) {
			return Category.RIVER;
		}
		if (river < 20.0 && height < 100) {
			return Category.SWAMP;
		}
		if (SpikeWaterPlan.regionOf(blockX, blockZ) == SpikeWaterPlan.Region.DRY) {
			return Category.DESERT;
		}
		return Category.PLAINS;
	}

	/** Die Kategorie, wie sie Minecraft pro Biom-Viertel (4 x 4 Bloecke) abfragt: am Mittelpunkt des Viertels. */
	public static Category categoryForQuart(int quartX, int quartZ) {
		return categoryAt(quartX * 4 + 2, quartZ * 4 + 2);
	}
}
