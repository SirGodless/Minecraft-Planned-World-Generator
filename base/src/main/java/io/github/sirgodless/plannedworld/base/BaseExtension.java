package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Registry;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.base.continent.ContinentStage;
import io.github.sirgodless.plannedworld.base.landform.LandformStage;
import io.github.sirgodless.plannedworld.base.random.RandomGenerators;
import io.github.sirgodless.plannedworld.base.settlement.PlotStage;
import io.github.sirgodless.plannedworld.base.shape.ShapeStage;
import io.github.sirgodless.plannedworld.base.terrain.BaseFieldsStage;
import io.github.sirgodless.plannedworld.base.terrain.ClimateStage;
import io.github.sirgodless.plannedworld.base.terrain.WaterBodiesStage;

/**
 * Our own base landscape as an extension. It only uses the public API (design doc, principle 6).
 * Very simple for now: height and moisture from noise, then hills, water, roads and a first village. A world may do
 * without any features.
 */
public final class BaseExtension implements Extension {

	public static final Id ID = new Id("plannedworld", "base");
	public static final Id HEIGHT = StandardFields.HEIGHT;
	public static final Id MOISTURE = StandardFields.MOISTURE;
	public static final Id TEMPERATURE = StandardFields.TEMPERATURE;

	/** Cell size of the coarse layer in blocks (design doc, section 12). */
	public static final int CELL_BLOCKS = 8;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public String version() {
		return "0.10.0";
	}

	@Override
	public void register(Registry registry) {
		registry.field(new FieldDef(HEIGHT, CELL_BLOCKS, 0));
		registry.field(new FieldDef(MOISTURE, CELL_BLOCKS, 0.5));
		registry.field(new FieldDef(TEMPERATURE, CELL_BLOCKS, 0.5));
		// Fine layers of the features: one cell per block, tiles only where features act
		registry.field(new FieldDef(StandardFields.TERRAIN_TARGET, 1, 0, true));
		registry.field(new FieldDef(StandardFields.TERRAIN_WEIGHT, 1, 0, true));
		registry.field(new FieldDef(StandardFields.TERRAIN_PROTECT, 1, 0, true));
		registry.field(new FieldDef(StandardFields.WATER_LEVEL, 1, StandardFields.NO_WATER, true));
		registry.field(new FieldDef(StandardFields.SURFACE, 1, 0, true));
		registry.field(new FieldDef(StandardFields.WATER_BODY_AREA, CELL_BLOCKS, 0));
		registry.field(new FieldDef(StandardFields.COAST_DISTANCE, StandardFields.COAST_CELL_BLOCKS, -StandardFields.COAST_RANGE));
		registry.field(new FieldDef(StandardFields.LANDFORM, StandardFields.COAST_CELL_BLOCKS, StandardFields.LANDFORM_PLAIN));
		registry.field(new FieldDef(StandardFields.LANDFORM_HEIGHT, StandardFields.COAST_CELL_BLOCKS, 0));
		registry.featureType(BaseFeatures.continent());
		registry.featureType(BaseFeatures.plain());
		registry.featureType(BaseFeatures.mountains());
		registry.featureType(BaseFeatures.plateau());
		registry.featureType(BaseFeatures.waterArea());
		registry.featureType(BaseFeatures.hill());
		registry.featureType(BaseFeatures.lake());
		registry.featureType(BaseFeatures.spring());
		registry.featureType(BaseFeatures.river());
		registry.featureType(BaseFeatures.road());
		registry.featureType(BaseFeatures.village());
		registry.featureType(BaseFeatures.marketPlot());
		registry.featureType(BaseFeatures.smithPlot());
		registry.featureType(BaseFeatures.market());
		registry.featureType(BaseFeatures.smith());
		for (var condition : BaseConditions.all()) {
			registry.condition(condition);
		}
		for (var condition : io.github.sirgodless.plannedworld.base.settlement.PlotConditions.all()) {
			registry.condition(condition);
		}
		for (var generator : RandomGenerators.all()) {
			registry.generator(generator);
		}
		registry.stage(new ContinentStage());
		registry.stage(new LandformStage());
		registry.stage(new BaseFieldsStage());
		registry.stage(new ClimateStage());
		registry.stage(new ShapeStage());
		registry.stage(new WaterBodiesStage());
		registry.stage(new PlotStage());
	}
}
