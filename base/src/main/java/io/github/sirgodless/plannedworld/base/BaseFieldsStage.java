package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Stage;
import io.github.sirgodless.plannedworld.api.StageContext;
import java.util.Set;

/** Grundfelder Hoehe (in Bloecken) und Feuchte (0 bis 1) aus Rauschen. */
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
		ctx.field(BaseExtension.HEIGHT).fill((x, z) -> 40 + 80 * ValueNoise.fbm(seed, 1, x / 3000.0, z / 3000.0, 5));
		ctx.field(BaseExtension.MOISTURE).fill((x, z) -> ValueNoise.fbm(seed, 2, x / 1500.0, z / 1500.0, 4));
	}
}
