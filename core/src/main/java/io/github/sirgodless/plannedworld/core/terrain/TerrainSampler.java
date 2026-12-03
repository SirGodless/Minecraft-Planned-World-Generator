package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.StandardFields;

/**
 * Computes a column from the fields and the seed alone. Pure: the result depends only on (x, z),
 * not on chunk borders or order. Transitions come from interpolated fields that are
 * shifted with fine noise before the biome is chosen. As a result edges follow neither the grid nor
 * the chunk borders (design doc, section 13).
 */
public final class TerrainSampler {

	private final FieldSource fields;
	private final long seed;
	private final int minY;
	private final int maxY;
	private final int seaLevel;

	public TerrainSampler(FieldSource fields, long seed, PlanDocument.Dimensions dims) {
		this.fields = fields;
		this.seed = seed;
		this.minY = dims.minY();
		this.maxY = dims.minY() + dims.height() - 1;
		this.seaLevel = dims.seaLevel();
	}

	public int seaLevel() {
		return seaLevel;
	}

	public Column column(int x, int z) {
		double px = x + 0.5;
		double pz = z + 0.5;
		double base = fields.sample(StandardFields.HEIGHT, px, pz);
		// Fine layers of the features: target height with weight, protection from fine detail, water level, surface
		double w = fields.nearest(StandardFields.TERRAIN_WEIGHT, px, pz);
		double protect = 0;
		double ground = base;
		if (w > 0) {
			ground = base * (1 - w) + fields.nearest(StandardFields.TERRAIN_TARGET, px, pz) * w;
			protect = fields.nearest(StandardFields.TERRAIN_PROTECT, px, pz);
		}
		double above = Math.max(0, ground - seaLevel);
		// Fine detail: mean zero, stronger on land (hills), weak in water
		double amp = ground < seaLevel ? 1.5 : 2.0 + 0.05 * above;
		double detail = amp * 2 * (Noise.fbm(seed, 100, px / 40.0, pz / 40.0, 3) - 0.5);
		double h = ground + detail * (1 - protect);
		int top = (int) Math.floor(h);
		top = Math.min(Math.max(top, minY + 1), maxY - 2);
		double wl = fields.nearest(StandardFields.WATER_LEVEL, px, pz);
		int water = wl == StandardFields.NO_WATER ? seaLevel : Math.max(seaLevel, (int) wl);
		int pathBlock = (int) fields.nearest(StandardFields.SURFACE, px, pz);

		// Climate values, shifted with noise so that biome borders run irregularly
		double t = fields.sample(StandardFields.TEMPERATURE, px, pz) + 0.07 * 2 * (Noise.fbm(seed, 101, px / 28.0, pz / 28.0, 2) - 0.5);
		double m = fields.sample(StandardFields.MOISTURE, px, pz) + 0.09 * 2 * (Noise.fbm(seed, 102, px / 28.0, pz / 28.0, 2) - 0.5);
		double band = 2.5 + 2.5 * Noise.fbm(seed, 103, px / 20.0, pz / 20.0, 2);
		double dx = fields.sample(StandardFields.HEIGHT, px + 4, pz) - fields.sample(StandardFields.HEIGHT, px - 4, pz);
		double dz = fields.sample(StandardFields.HEIGHT, px, pz + 4) - fields.sample(StandardFields.HEIGHT, px, pz - 4);
		double slope = Math.sqrt(dx * dx + dz * dz) / 8.0;

		String biome = BiomeRules.choose(top - seaLevel + 0.5, band, slope, t, m);
		if (water > seaLevel && top < water) {
			biome = t < 0.18 ? "minecraft:frozen_river" : "minecraft:river";
		}
		int surface;
		int filler;
		if (top < water) {
			boolean gravel = biome.equals("minecraft:deep_ocean") || biome.equals("minecraft:frozen_ocean");
			surface = gravel ? Blocks.GRAVEL : Blocks.SAND;
			filler = surface;
		} else {
			switch (biome) {
				case "minecraft:desert", "minecraft:beach", "minecraft:snowy_beach" -> {
					surface = Blocks.SAND;
					filler = Blocks.SAND;
				}
				case "minecraft:frozen_peaks", "minecraft:snowy_slopes" -> {
					surface = Blocks.SNOW_BLOCK;
					filler = Blocks.STONE;
				}
				case "minecraft:stony_peaks" -> {
					surface = Blocks.STONE;
					filler = Blocks.STONE;
				}
				default -> {
					surface = Blocks.GRASS_BLOCK;
					filler = Blocks.DIRT;
				}
			}
		}
		if (pathBlock != 0 && top >= water) {
			surface = pathBlock;
		}
		return new Column(top, water, surface, filler, biome);
	}

	/** Only the biome, for the biome source. */
	public String biome(int x, int z) {
		return column(x, z).biome();
	}
}
