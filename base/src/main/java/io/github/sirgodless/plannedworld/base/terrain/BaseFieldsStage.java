package io.github.sirgodless.plannedworld.base.terrain;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.math.Smooth;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.base.BaseFeatures;
import io.github.sirgodless.plannedworld.base.continent.ContinentStage;
import java.util.Set;

/**
 * Base fields height (in blocks) and moisture (0 to 1). The height is a smooth profile over the distance to the coast
 * ({@link StandardFields#COAST_DISTANCE}): a gentle plain on land and a shelf that sinks to the sea floor, plus the height of
 * the landforms ({@link StandardFields#LANDFORM_HEIGHT}). Smaller relief comes from features (hills, rivers), not from this stage.
 */
public final class BaseFieldsStage implements Stage {

	private static final Id ID = new Id("plannedworld", "base_fields");
	/** Depth of the sea floor below sea level (deep ocean starts at 22). */
	private static final double FLOOR_DEPTH = 60;
	/** Distance from the coast at which the sea floor is reached. */
	private static final double SHELF_WIDTH = 700;
	/** Height of the land above sea level at the coast and inland. */
	private static final double COAST_HEIGHT = 1;
	private static final double PLAIN_HEIGHT = 12;
	/** Distance from the coast over which the land rises to the plain. */
	private static final double RISE_WIDTH = 180;
	/** Amplitude of the gentle undulation of the plain, and the distance from the coast at which it is fully active. */
	private static final double UNDULATION = 6;
	private static final double UNDULATION_FADE = 400;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> readsFields() {
		return Set.of(StandardFields.COAST_DISTANCE, StandardFields.LANDFORM_HEIGHT);
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(BaseExtension.HEIGHT, BaseExtension.MOISTURE);
	}

	@Override
	public void run(StageContext ctx) {
		long seed = ctx.seed();
		long sea = ctx.document().dimensions().seaLevel();
		FieldGrid coast = ctx.field(StandardFields.COAST_DISTANCE);
		FieldGrid landforms = ctx.field(StandardFields.LANDFORM_HEIGHT);
		double ceiling = ctx.document().dimensions().minY() + ctx.document().dimensions().height() - 8;
		// Implicit continent: the sea floor must be reached at the world border
		double shelf = ctx.features().byType(BaseFeatures.CONTINENT).isEmpty()
				? Math.min(SHELF_WIDTH, ContinentStage.implicitInset(ctx.worldSize()))
				: SHELF_WIDTH;
		ctx.field(BaseExtension.HEIGHT).fill((x, z) -> {
			double d = coast.sample(x, z);
			double landform = landforms.sample(x, z);
			if (d < 0) {
				double t = Math.min(1, -d / shelf);
				// the landforms fade out over 150 blocks of sea, so that a water area can open into it
				return sea + COAST_HEIGHT - (COAST_HEIGHT + FLOOR_DEPTH) * (1 - (1 - t) * (1 - t)) + landform * Smooth.step(1 + d / 150);
			}
			double rise = Smooth.step(d / RISE_WIDTH);
			double undulation = (ValueNoise.fbm(seed, 1, x / 2500.0, z / 2500.0, 4) - 0.5) * 2 * UNDULATION * Smooth.step(d / UNDULATION_FADE);
			return Math.min(ceiling, sea + COAST_HEIGHT + (PLAIN_HEIGHT - COAST_HEIGHT) * rise + undulation + landform);
		});
		ctx.field(BaseExtension.MOISTURE).fill((x, z) -> {
			double v = (ValueNoise.fbm(seed, 2, x / 1500.0, z / 1500.0, 4) - 0.5) * 2.4 + 0.5;
			return Math.min(1, Math.max(0, v));
		});
	}
}
