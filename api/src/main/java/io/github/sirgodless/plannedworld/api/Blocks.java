package io.github.sirgodless.plannedworld.api;

import java.util.List;

/** Block-Palette von Kern und Erweiterungen. Der Adapter bildet die Namen auf Block-Zustaende ab. Nur Vanilla-Bloecke. */
public final class Blocks {

	private Blocks() {
	}

	public static final int AIR = 0;
	public static final int STONE = 1;
	public static final int DEEPSLATE = 2;
	public static final int BEDROCK = 3;
	public static final int DIRT = 4;
	public static final int GRASS_BLOCK = 5;
	public static final int SAND = 6;
	public static final int GRAVEL = 7;
	public static final int WATER = 8;
	public static final int SNOW_BLOCK = 9;
	public static final int ICE = 10;
	public static final int DIRT_PATH = 11;
	public static final int COBBLESTONE = 12;

	public static final List<String> NAMES = List.of(
			"minecraft:air", "minecraft:stone", "minecraft:deepslate", "minecraft:bedrock", "minecraft:dirt",
			"minecraft:grass_block", "minecraft:sand", "minecraft:gravel", "minecraft:water", "minecraft:snow_block",
			"minecraft:ice", "minecraft:dirt_path", "minecraft:cobblestone");
}
