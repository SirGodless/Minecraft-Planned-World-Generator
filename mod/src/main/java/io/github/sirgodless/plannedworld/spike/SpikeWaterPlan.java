package io.github.sirgodless.plannedworld.spike;

/**
 * SPIKE 3: Testplan fuer Wasser pro Spalte, drei feste Regionen.
 *
 * <ul>
 *   <li>LAKE: Wasserstand 100, also deutlich ueber dem Meeresspiegel (63)</li>
 *   <li>DRY: kein Wasser, auch nicht in Senken unter dem Meeresspiegel</li>
 *   <li>SEA: Vanilla-Verhalten (Wasser bis zum Meeresspiegel)</li>
 * </ul>
 */
public final class SpikeWaterPlan {

	/** Wert fuer "kein Wasser in dieser Spalte". Muss unter dem tiefsten Block liegen. */
	public static final int NO_WATER = -4064;
	public static final int LAKE_LEVEL = 100;

	public enum Region { LAKE, DRY, SEA }

	private SpikeWaterPlan() {
	}

	public static Region regionOf(int x, int z) {
		if (x >= -120 && x < -40 && z >= -120 && z < -40) {
			return Region.LAKE;
		}
		if (x >= 40 && x < 120 && z >= 40 && z < 120) {
			return Region.DRY;
		}
		return Region.SEA;
	}

	/**
	 * Wasserstand der Spalte. Wasser fuellt alle nicht-festen Bloecke mit {@code y < Wasserstand}.
	 *
	 * @param seaLevel Meeresspiegel der Noise Settings
	 */
	public static int waterLevelAt(int x, int z, int seaLevel) {
		return switch (regionOf(x, z)) {
			case LAKE -> LAKE_LEVEL;
			case DRY -> NO_WATER;
			case SEA -> seaLevel;
		};
	}
}
