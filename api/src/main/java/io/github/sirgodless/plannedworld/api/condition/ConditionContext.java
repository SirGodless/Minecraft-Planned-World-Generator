package io.github.sirgodless.plannedworld.api.condition;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import java.util.Optional;

/**
 * What a {@link Condition} may read (design doc, section 6): fields it names, the feature index, parameters and
 * attributes of the features. No players, no clock, no randomness. Everything is read-only.
 */
public interface ConditionContext {

	/** The feature whose condition is evaluated. For a candidate position, its geometry lies at the candidate. */
	PlacedFeature subject();

	FeatureType subjectType();

	/** Position at which the condition is evaluated: the anchor of the feature or the candidate of a plot search. */
	double x();

	double z();

	long seed();

	PlanDocument document();

	/** Index over the features of the document (hand-placed and generated alike), without features created by dependencies. */
	FeatureIndex features();

	/** Field by ID. Only fields that the condition names in {@link Condition#readsFields()}. */
	FieldGrid field(Id id);

	/** Terrain height without fine detail after all shaping stages that run before the resolution. */
	double groundHeight(double x, double z);

	/** Whether the surface of the terrain at this position lies below a water level (sea, river or lake). */
	boolean underwater(double x, double z);

	Optional<FeatureType> featureType(Id id);

	/** Evaluates a nested condition at the same position (for combinations). */
	ConditionResult evaluate(ConditionSpec spec);
}
