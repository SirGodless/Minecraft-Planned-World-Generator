package io.github.sirgodless.plannedworld.api.stage;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;

/** Read-only view of a stage on document, index, fields and randomness. */
public interface StageContext {

	long seed();

	long worldSize();

	PlanDocument document();

	FeatureIndex features();

	/** Field by ID. Only fields that the stage names as read or written. */
	FieldGrid field(Id id);

	/** Random stream from seed and feature ID, independent of the computation order. */
	Rng randomFor(String featureId);

	/** Random stream from seed and stage ID. */
	Rng randomForStage();

	/** Registered type for an ID, so that stages can look up tags, parameters and claims of other features. */
	java.util.Optional<FeatureType> featureType(Id id);

	/**
	 * Result of the resolution of conditions and dependencies. Only for stages that run after
	 * {@link StandardStages#RESOLVE}; otherwise {@link IllegalStateException}.
	 */
	ResolvedPlan resolved();

	MessageSink messages();
}
