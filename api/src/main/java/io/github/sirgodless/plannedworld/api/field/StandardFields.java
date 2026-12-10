package io.github.sirgodless.plannedworld.api.field;

import io.github.sirgodless.plannedworld.api.Id;

/**
 * Fields that the base landscape provides and the terrain reads. Other extensions may
 * read them and change them with their contributions (design doc, section 10).
 */
public final class StandardFields {

	private StandardFields() {
	}

	/** Terrain height in blocks (without fine detail). */
	public static final Id HEIGHT = new Id("plannedworld", "height");

	/** Moisture from 0 to 1. */
	public static final Id MOISTURE = new Id("plannedworld", "moisture");

	/** Temperature from 0 (cold) to 1 (hot). */
	public static final Id TEMPERATURE = new Id("plannedworld", "temperature");

	/** Target height of the features (fine field, one cell per block). Applies where {@link #TERRAIN_WEIGHT} is greater than 0. */
	public static final Id TERRAIN_TARGET = new Id("plannedworld", "terrain_target");

	/** How strongly the target height applies (0 to 1, fine field). */
	public static final Id TERRAIN_WEIGHT = new Id("plannedworld", "terrain_weight");

	/** Protection against contributions of lower priority (0 to 1, fine field, only needed while baking). */
	public static final Id TERRAIN_PROTECT = new Id("plannedworld", "terrain_protect");

	/** Water level of rivers and lakes (fine field). {@link #NO_WATER} where none is set. */
	public static final Id WATER_LEVEL = new Id("plannedworld", "water_level");

	/** Surface block from {@link Blocks} (fine field), 0 if the block follows from the biome. */
	public static final Id SURFACE = new Id("plannedworld", "surface");

	/**
	 * Area in square blocks of the connected body of water that the cell belongs to (coarse field, 0 without
	 * water). Rivers, lakes and the sea count as water. Published for conditions such as "near water".
	 */
	public static final Id WATER_BODY_AREA = new Id("plannedworld", "water_body_area");

	/**
	 * Signed distance in blocks to the nearest coast (coarse field, cell size {@link #COAST_CELL_BLOCKS}). Positive on land,
	 * negative at sea, clamped to plus or minus {@link #COAST_RANGE}. Written from the continents of the plan.
	 */
	public static final Id COAST_DISTANCE = new Id("plannedworld", "coast_distance");

	/** Cell size of {@link #COAST_DISTANCE} in blocks. */
	public static final int COAST_CELL_BLOCKS = 32;

	/** Clamp of {@link #COAST_DISTANCE} in blocks; farther from the coast the value stays at this distance. */
	public static final double COAST_RANGE = 1024;

	/**
	 * Class of the landform that contains the cell (coarse field, cell size {@link #COAST_CELL_BLOCKS}), as a whole number:
	 * 0 plain (also where no landform is drawn), 1 mountains, 2 plateau, 3 water area. Read with {@code nearest}, it is a
	 * class and not a quantity. For generators and biomes.
	 */
	public static final Id LANDFORM = new Id("plannedworld", "landform");

	/** Height in blocks that the landforms add to the base height (coarse field, smooth, negative for water areas). */
	public static final Id LANDFORM_HEIGHT = new Id("plannedworld", "landform_height");

	public static final int LANDFORM_PLAIN = 0;
	public static final int LANDFORM_MOUNTAINS = 1;
	public static final int LANDFORM_PLATEAU = 2;
	public static final int LANDFORM_WATER = 3;

	public static final double NO_WATER = -32768;
}
