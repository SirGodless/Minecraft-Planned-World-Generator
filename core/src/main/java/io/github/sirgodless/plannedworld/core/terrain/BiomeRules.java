package io.github.sirgodless.plannedworld.core.terrain;

import java.util.List;

/**
 * Mapping of height, temperature and moisture to a biome entry (vanilla names). For now a
 * fixed table, later data-driven (design doc, section 13).
 */
public final class BiomeRules {

	private BiomeRules() {
	}

	/** All biomes that {@link #choose} can return. The biome source of the adapter must contain them. */
	public static final List<String> ALL = List.of(
			"minecraft:ocean", "minecraft:deep_ocean", "minecraft:warm_ocean", "minecraft:frozen_ocean",
			"minecraft:beach", "minecraft:snowy_beach",
			"minecraft:plains", "minecraft:forest", "minecraft:dark_forest", "minecraft:swamp",
			"minecraft:taiga", "minecraft:snowy_taiga", "minecraft:snowy_plains",
			"minecraft:desert", "minecraft:savanna", "minecraft:jungle",
			"minecraft:windswept_hills", "minecraft:snowy_slopes", "minecraft:stony_peaks", "minecraft:frozen_peaks",
			"minecraft:river", "minecraft:frozen_river");

	/**
	 * @param depth height above sea level (negative under water)
	 * @param beachBand width of the beach above sea level in blocks (with noise)
	 * @param slope slope (height difference per block)
	 * @param t temperature 0 to 1
	 * @param m moisture 0 to 1
	 */
	public static String choose(double depth, double beachBand, double slope, double t, double m) {
		if (depth < 0) {
			if (t < 0.18) {
				return "minecraft:frozen_ocean";
			}
			if (depth < -22) {
				return "minecraft:deep_ocean";
			}
			return t > 0.78 ? "minecraft:warm_ocean" : "minecraft:ocean";
		}
		if (depth < beachBand && slope < 0.7) {
			return t < 0.2 ? "minecraft:snowy_beach" : "minecraft:beach";
		}
		if (depth > 72) {
			return t < 0.38 ? "minecraft:frozen_peaks" : "minecraft:stony_peaks";
		}
		if (depth > 50) {
			return t < 0.3 ? "minecraft:snowy_slopes" : "minecraft:windswept_hills";
		}
		if (t < 0.25) {
			return m > 0.5 ? "minecraft:snowy_taiga" : "minecraft:snowy_plains";
		}
		if (t < 0.45) {
			return m > 0.5 ? "minecraft:taiga" : "minecraft:plains";
		}
		if (t < 0.72) {
			if (m > 0.78 && depth < 8) {
				return "minecraft:swamp";
			}
			if (m > 0.68) {
				return "minecraft:dark_forest";
			}
			return m > 0.45 ? "minecraft:forest" : "minecraft:plains";
		}
		if (m < 0.36) {
			return "minecraft:desert";
		}
		return m < 0.6 ? "minecraft:savanna" : "minecraft:jungle";
	}
}
