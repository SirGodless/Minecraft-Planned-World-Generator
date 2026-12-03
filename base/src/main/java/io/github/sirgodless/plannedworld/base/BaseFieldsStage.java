package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Stage;
import io.github.sirgodless.plannedworld.api.StageContext;
import java.util.Set;

/** Base fields height (in blocks) and moisture (0 to 1) from noise. */
final class BaseFieldsStage implements Stage {

	private static final Id ID = new Id("plannedworld", "base_fields");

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
		ctx.field(BaseExtension.HEIGHT).fill((x, z) -> {
			// Noise is mostly between 0.25 and 0.75: stretched around 0.5. Below zero gently falling (sea),
			// above that steeper and with additional rise at large values (mountains).
			double e = ValueNoise.fbm(seed, 1, x / 3000.0, z / 3000.0, 5) - 0.5;
			double rise = Math.max(0, e - 0.08);
			return sea + (e < 0 ? 260 * e : 200 * e + 900 * rise * rise);
		});
		ctx.field(BaseExtension.MOISTURE).fill((x, z) -> {
			double v = (ValueNoise.fbm(seed, 2, x / 1500.0, z / 1500.0, 4) - 0.5) * 2.4 + 0.5;
			return Math.min(1, Math.max(0, v));
		});
	}
}
