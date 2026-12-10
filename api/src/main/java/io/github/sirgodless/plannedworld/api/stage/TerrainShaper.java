package io.github.sirgodless.plannedworld.api.stage;

import io.github.sirgodless.plannedworld.api.model.PlacedFeature;

/** Shapes the terrain for one feature (design doc, section 5: contribution to fields). Must be deterministic. */
@FunctionalInterface
public interface TerrainShaper {

	void shape(ShapeContext context, PlacedFeature feature);
}
