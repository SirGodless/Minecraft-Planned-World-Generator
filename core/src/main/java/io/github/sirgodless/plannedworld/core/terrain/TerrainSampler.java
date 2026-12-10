package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;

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
		Probe p = compute(x, z, false);
		return new Column(p.top(), p.water(), p.surface(), p.filler(), p.biome());
	}

	/**
	 * Everything the sampler works with at a position, for the debug views: for every value the one stored in the plan and
	 * the one that is really used (after blending with the features and the fine noise). {@link #column} gives the same
	 * result for the same position.
	 */
	public Probe probe(int x, int z) {
		return compute(x, z, true);
	}

	private Probe compute(int x, int z, boolean full) {
		double px = x + 0.5;
		double pz = z + 0.5;
		double base = fields.sample(StandardFields.HEIGHT, px, pz);
		// Fine layers of the features: target height with weight, protection from fine detail, water level, surface
		double w = fields.nearest(StandardFields.TERRAIN_WEIGHT, px, pz);
		double protect = 0;
		double target = 0;
		double ground = base;
		if (w > 0) {
			target = fields.nearest(StandardFields.TERRAIN_TARGET, px, pz);
			ground = base * (1 - w) + target * w;
			protect = fields.nearest(StandardFields.TERRAIN_PROTECT, px, pz);
		}
		double above = Math.max(0, ground - seaLevel);
		// Fine detail: mean zero, stronger on land (hills), weak in water
		double amp = ground < seaLevel ? 1.5 : 2.0 + 0.05 * above;
		double detail = amp * 2 * (ValueNoise.fbm(seed, 100, px / 40.0, pz / 40.0, 3) - 0.5);
		double h = ground + detail * (1 - protect);
		int top = (int) Math.floor(h);
		top = Math.min(Math.max(top, minY + 1), maxY - 2);
		double wl = fields.nearest(StandardFields.WATER_LEVEL, px, pz);
		int water = wl == StandardFields.NO_WATER ? seaLevel : Math.max(seaLevel, (int) wl);
		int pathBlock = (int) fields.nearest(StandardFields.SURFACE, px, pz);

		// Climate values, shifted with noise so that biome borders run irregularly
		double planT = fields.sample(StandardFields.TEMPERATURE, px, pz);
		double planM = fields.sample(StandardFields.MOISTURE, px, pz);
		double t = planT + 0.07 * 2 * (ValueNoise.fbm(seed, 101, px / 28.0, pz / 28.0, 2) - 0.5);
		double m = planM + 0.09 * 2 * (ValueNoise.fbm(seed, 102, px / 28.0, pz / 28.0, 2) - 0.5);
		double band = 2.5 + 2.5 * ValueNoise.fbm(seed, 103, px / 20.0, pz / 20.0, 2);
		double dx = fields.sample(StandardFields.HEIGHT, px + 4, pz) - fields.sample(StandardFields.HEIGHT, px - 4, pz);
		double dz = fields.sample(StandardFields.HEIGHT, px, pz + 4) - fields.sample(StandardFields.HEIGHT, px, pz - 4);
		double slope = Math.sqrt(dx * dx + dz * dz) / 8.0;

		BiomeRules.Decision decision = BiomeRules.decide(top - seaLevel + 0.5, band, slope, t, m);
		String biome = decision.biome();
		String rule = decision.rule();
		if (water > seaLevel && top < water) {
			boolean frozen = t < 0.18;
			biome = frozen ? "minecraft:frozen_river" : "minecraft:river";
			rule = frozen ? "river.frozen" : "river";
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
		String planBiome = null;
		String planRule = null;
		double planWaterBody = 0;
		double planCoast = 0;
		double planLandform = 0;
		double planLandformHeight = 0;
		if (full) {
			// What the plan alone says: the same rules with the stored values, without any fine noise (the beach band at its mean)
			double planGround = ground;
			BiomeRules.Decision plan = BiomeRules.decide(planGround - seaLevel + 0.5, 3.75, slope, planT, planM);
			planBiome = plan.biome();
			planRule = plan.rule();
			if (wl != StandardFields.NO_WATER && Math.max(seaLevel, (int) wl) > seaLevel && Math.floor(planGround) < Math.max(seaLevel, (int) wl)) {
				boolean frozen = planT < 0.18;
				planBiome = frozen ? "minecraft:frozen_river" : "minecraft:river";
				planRule = frozen ? "river.frozen" : "river";
			}
			planWaterBody = fields.nearest(StandardFields.WATER_BODY_AREA, px, pz);
			planCoast = fields.sample(StandardFields.COAST_DISTANCE, px, pz);
			planLandform = fields.nearest(StandardFields.LANDFORM, px, pz);
			planLandformHeight = fields.sample(StandardFields.LANDFORM_HEIGHT, px, pz);
		}
		return new Probe(base, ground, planT, planM, w, target, protect, wl, pathBlock, planWaterBody, planCoast, planLandform, planLandformHeight, planBiome, planRule,
				h, top, detail * (1 - protect), t, m, band, slope, water, surface, filler, biome, rule);
	}

	/** Only the biome, for the biome source. */
	public String biome(int x, int z) {
		return column(x, z).biome();
	}
}
