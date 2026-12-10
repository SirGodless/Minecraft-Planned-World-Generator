package io.github.sirgodless.plannedworld.api.generate;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import java.util.Optional;

/**
 * What a {@link FeatureGenerator} may read. Everything is read-only and deterministic: the document, the plan as it
 * is before this phase, the conditions of the feature types and a random stream that depends only on the seed, the
 * generator and a key.
 */
public interface GeneratorContext {

	long seed();

	long worldSize();

	PlanDocument document();

	/** All features so far: hand-placed ones, earlier phases and generators, but not the output of this generator. */
	FeatureIndex features();

	/** Random stream from the seed, the ID of the generator and the key. Not influenced by other generators. */
	Rng random(String key);

	Optional<FeatureType> featureType(Id id);

	/** All registered feature types, sorted by ID. */
	java.util.List<FeatureType> featureTypes();

	/** Whether the document forbids this type (block list, by type or namespace). */
	boolean blocked(Id type);

	/**
	 * Evaluates the conditions of the candidate (its own, otherwise the defaults of its type) at its anchor. The weight is
	 * the product of the weights of the conditions.
	 */
	ConditionResult evaluate(Feature candidate);

	/**
	 * Like {@link #evaluate(Feature)} with the given conditions instead. For features that shape the terrain themselves: after
	 * the shaping their own conditions would see their own basin or hill, so the generator checks the place beforehand and
	 * does not attach the conditions to the feature.
	 */
	ConditionResult evaluate(Feature candidate, java.util.List<ConditionSpec> conditions);

	/** For notes to the author of the world, for example that fewer features than requested found a place. */
	MessageSink messages();

	/** ID of the running generator as text, the source of its messages and the origin of its features. */
	String generatorId();

	/** Terrain height without fine detail as in {@link ConditionContext#groundHeight}, from the plan before this phase. */
	double groundHeight(double x, double z);

	boolean underwater(double x, double z);
}
