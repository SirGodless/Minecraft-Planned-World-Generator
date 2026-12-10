package io.github.sirgodless.plannedworld.api.model;

/**
 * The levels of the world, coarse to fine (terrain redesign, section 3). A feature type may name its tier
 * ({@link FeatureType.Builder#tier(int)}). The tier gives the rough order of generation and the direction of dependencies:
 * a type may only need a type of the same or a coarser level (a tier number that is not greater), and a part is never
 * coarser than its parent. A parent does not depend on its subtree.
 */
public final class Tiers {

	/** No tier: the type is not ordered by tier and exempt from the checks. */
	public static final int NONE = 0;
	/** Continents (polygons). */
	public static final int CONTINENT = 1;
	/** Landforms: mountain region, plain, plateau, water area (polygons). */
	public static final int LANDFORM = 2;
	/** Details: hill, ridge, cliff, canyon, volcano, lake, river. */
	public static final int DETAIL = 3;
	/** Settlements: village, market, smith. */
	public static final int SETTLEMENT = 4;
	/** Networks: roads. */
	public static final int NETWORK = 5;
	/** Highest tier that a type may name. */
	public static final int MAX = 9;

	private Tiers() {
	}

	/**
	 * Generator phase for the types of a tier (the tier minus one, so continents are phase 0). Phases of lower tiers run
	 * first. Gaps are free: a phase without generators costs nothing.
	 */
	public static int phaseOf(int tier) {
		return Math.max(0, tier - 1);
	}
}
