package io.github.sirgodless.plannedworld.base.terrain;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import java.util.Set;

/** Temperature from noise, colder upwards. Reads the height and therefore follows the base fields. */
public final class ClimateStage implements Stage {

	private static final Id ID = new Id("plannedworld", "climate");

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> readsFields() {
		return Set.of(BaseExtension.HEIGHT);
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(BaseExtension.TEMPERATURE);
	}

	@Override
	public void run(StageContext ctx) {
		long seed = ctx.seed();
		double sea = ctx.document().dimensions().seaLevel();
		FieldGrid height = ctx.field(BaseExtension.HEIGHT);
		ctx.field(BaseExtension.TEMPERATURE).fill((x, z) -> {
			double v = (ValueNoise.fbm(seed, 3, x / 5000.0, z / 5000.0, 3) - 0.5) * 2.6 + 0.55;
			v -= 0.006 * Math.max(0, height.sample(x, z) - sea);
			return Math.min(1, Math.max(0, v));
		});
	}
}
