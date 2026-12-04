package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Stage;
import io.github.sirgodless.plannedworld.api.StageContext;
import java.util.Set;

/**
 * Base fields height (in blocks) and moisture (0 to 1) from noise. The height falls to deep ocean towards the border of
 * the world, so that land never reaches the border and every world is an island group.
 */
final class BaseFieldsStage implements Stage {

	private static final Id ID = new Id("plannedworld", "base_fields");
	/** Depth of the ocean floor at the border below sea level (deep ocean starts at 22). */
	private static final double EDGE_DEPTH = 60;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(BaseExtension.HEIGHT, BaseExtension.MOISTURE);
	}

	@Override
	public void run(StageContext ctx) {
		long seed = ctx.seed();
		long sea = ctx.document().dimensions().seaLevel();
		long size = ctx.document().worldSize();
		double half = size / 2.0;
		// Width of the zone in which the terrain sinks to the ocean floor: 6 percent of the world, between 128 and 1024 blocks
		double margin = Math.min(size / 4.0, Math.max(128, Math.min(1024, size * 0.06)));
		double floor = sea - EDGE_DEPTH;
		ctx.field(BaseExtension.HEIGHT).fill((x, z) -> {
			// Noise is mostly between 0.25 and 0.75: stretched around 0.5. Below zero gently falling (sea),
			// above that steeper and with additional rise at large values (mountains).
			double e = ValueNoise.fbm(seed, 1, x / 3000.0, z / 3000.0, 5) - 0.5;
			double rise = Math.max(0, e - 0.08);
			double h = sea + (e < 0 ? 260 * e : 200 * e + 900 * rise * rise);
			// Distance to the nearest border, smoothly from the ocean floor at the border to the noise inside
			double d = Math.min(Math.min(x + half, half - x), Math.min(z + half, half - z));
			double t = Math.max(0, Math.min(1, d / margin));
			double s = t * t * (3 - 2 * t);
			return floor + (h - floor) * s;
		});
		ctx.field(BaseExtension.MOISTURE).fill((x, z) -> {
			double v = (ValueNoise.fbm(seed, 2, x / 1500.0, z / 1500.0, 4) - 0.5) * 2.4 + 0.5;
			return Math.min(1, Math.max(0, v));
		});
	}
}
