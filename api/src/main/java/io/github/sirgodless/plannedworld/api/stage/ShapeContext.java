package io.github.sirgodless.plannedworld.api.stage;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.field.Contribution;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import java.util.OptionalDouble;

/**
 * What a {@link TerrainShaper} sees and may write. Coordinates are world blocks; the fine
 * layers have one cell per block. Features are shaped from high to low priority, so a shaper
 * sees the terrain of features with higher priority.
 *
 * <p>Use {@code StrictMath} for math with angles and powers: {@code Math} may differ by one bit depending
 * on the JIT tier and would make the result depend on the machine.
 */
public interface ShapeContext {

	long seed();

	PlanDocument document();

	FeatureIndex features();

	/** Height of the base landscape, without features and without fine detail. */
	double baseHeight(double x, double z);

	/** Height after the features shaped so far, without fine detail. */
	double groundHeight(double x, double z);

	/** Contribution to the height of the cell. No effect outside the world. The priority comes from the feature. */
	void contribute(int x, int z, Contribution c);

	/** Sets the water level of the cell: water fills all blocks up to {@code level - 1}. Only takes effect if none is set yet. */
	void setWater(int x, int z, int level);

	/** Sets the surface block of the cell (number from {@link Blocks}). Only takes effect if none is set yet. */
	void setSurface(int x, int z, int block);

	/** How strongly the cell is already protected by features of higher priority (0 to 1). */
	double protection(int x, int z);

	/** Registered type for an ID. */
	java.util.Optional<FeatureType> featureType(Id id);

	/** Water level of the cell or empty. */
	OptionalDouble waterLevel(int x, int z);

	/** Values computed by the shaper of a feature, readable for features of lower priority. */
	void setAttribute(String featureId, String key, double value);

	OptionalDouble attribute(String featureId, String key);

	Rng randomFor(String featureId);

	MessageSink messages();
}
