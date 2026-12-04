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

	/** The rule that picked a biome, as short identifiers in the order they are checked. The ordinal is the layer value. */
	public static final List<String> RULES = List.of(
			"water.frozen", "water.deep", "water.warm", "water.ocean",
			"beach.snowy", "beach",
			"height.frozen_peaks", "height.stony_peaks", "height.snowy_slopes", "height.windswept_hills",
			"cold.snowy_taiga", "cold.snowy_plains",
			"cool.taiga", "cool.plains",
			"mild.swamp", "mild.dark_forest", "mild.forest", "mild.plains",
			"hot.desert", "hot.savanna", "hot.jungle",
			"river", "river.frozen");

	/** A biome and the rule that chose it (an entry of {@link #RULES}). */
	public record Decision(String biome, String rule) {
		public int ruleId() {
			return RULES.indexOf(rule);
		}
	}

	private static Decision d(String biome, String rule) {
		return new Decision(biome, rule);
	}

	/**
	 * @param depth height above sea level (negative under water)
	 * @param beachBand width of the beach above sea level in blocks (with noise)
	 * @param slope slope (height difference per block)
	 * @param t temperature 0 to 1
	 * @param m moisture 0 to 1
	 */
	public static String choose(double depth, double beachBand, double slope, double t, double m) {
		return decide(depth, beachBand, slope, t, m).biome();
	}

	/** Same as {@link #choose} but also says which rule decided. */
	public static Decision decide(double depth, double beachBand, double slope, double t, double m) {
		if (depth < 0) {
			if (t < 0.18) {
				return d("minecraft:frozen_ocean", "water.frozen");
			}
			if (depth < -22) {
				return d("minecraft:deep_ocean", "water.deep");
			}
			return t > 0.78 ? d("minecraft:warm_ocean", "water.warm") : d("minecraft:ocean", "water.ocean");
		}
		if (depth < beachBand && slope < 0.7) {
			return t < 0.2 ? d("minecraft:snowy_beach", "beach.snowy") : d("minecraft:beach", "beach");
		}
		if (depth > 72) {
			return t < 0.38 ? d("minecraft:frozen_peaks", "height.frozen_peaks") : d("minecraft:stony_peaks", "height.stony_peaks");
		}
		if (depth > 50) {
			return t < 0.3 ? d("minecraft:snowy_slopes", "height.snowy_slopes") : d("minecraft:windswept_hills", "height.windswept_hills");
		}
		if (t < 0.25) {
			return m > 0.5 ? d("minecraft:snowy_taiga", "cold.snowy_taiga") : d("minecraft:snowy_plains", "cold.snowy_plains");
		}
		if (t < 0.45) {
			return m > 0.5 ? d("minecraft:taiga", "cool.taiga") : d("minecraft:plains", "cool.plains");
		}
		if (t < 0.72) {
			if (m > 0.78 && depth < 8) {
				return d("minecraft:swamp", "mild.swamp");
			}
			if (m > 0.68) {
				return d("minecraft:dark_forest", "mild.dark_forest");
			}
			return m > 0.45 ? d("minecraft:forest", "mild.forest") : d("minecraft:plains", "mild.plains");
		}
		if (m < 0.36) {
			return d("minecraft:desert", "hot.desert");
		}
		return m < 0.6 ? d("minecraft:savanna", "hot.savanna") : d("minecraft:jungle", "hot.jungle");
	}
}
