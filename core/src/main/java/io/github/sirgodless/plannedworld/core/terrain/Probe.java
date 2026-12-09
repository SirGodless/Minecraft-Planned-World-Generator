package io.github.sirgodless.plannedworld.core.terrain;

/**
 * Every value the terrain sampler works with at one position, for the debug views. The values come in two kinds:
 * what the plan stores (the field as it is read, before any blending with features and before the fine noise) and what is
 * really used (after blending and noise).
 *
 * @param planHeight height field (interpolated), the base height of the landscape
 * @param planGround height after blending with the target heights of the features, still without noise
 * @param planTemperature temperature field (interpolated)
 * @param planMoisture moisture field (interpolated)
 * @param planWeight weight of the target heights of the features (0 to 1)
 * @param planTarget target height of the features (only meaningful where the weight is above 0)
 * @param planProtect protection of the feature area from the fine detail (0 to 1)
 * @param planWaterLevel stored water level of rivers and lakes, {@code StandardFields.NO_WATER} if none
 * @param planSurface stored surface block of the features (0 if none)
 * @param planWaterBody area of the water body in square blocks (0 if none); only set by {@link TerrainSampler#probe}
 * @param planCoast signed distance to the coast in blocks, positive on land (interpolated); only set by {@link TerrainSampler#probe}
 * @param planLandform landform class of the cell (0 plain, 1 mountains, 2 plateau, 3 water area); only set by {@link TerrainSampler#probe}
 * @param planLandformHeight height that the landforms add to the base height, in blocks (interpolated); only set by {@link TerrainSampler#probe}
 * @param planBiome biome from the stored values alone; only set by {@link TerrainSampler#probe}
 * @param planRule rule that chose it; only set by {@link TerrainSampler#probe}
 * @param height final height before rounding (ground plus detail)
 * @param top topmost solid block
 * @param detail fine noise applied to the height, in blocks
 * @param temperature temperature with noise
 * @param moisture moisture with noise
 * @param beachBand width of the beach in blocks (noise)
 * @param slope slope of the base height (height difference per block)
 * @param water level up to which water stands (at least the sea level)
 * @param surface surface block
 * @param filler block below the surface
 * @param biome chosen biome
 * @param rule rule that chose it, an entry of {@link BiomeRules#RULES}
 */
public record Probe(
		double planHeight, double planGround, double planTemperature, double planMoisture,
		double planWeight, double planTarget, double planProtect, double planWaterLevel, int planSurface,
		double planWaterBody, double planCoast, double planLandform, double planLandformHeight, String planBiome, String planRule,
		double height, int top, double detail, double temperature, double moisture, double beachBand, double slope,
		int water, int surface, int filler, String biome, String rule) {
}
