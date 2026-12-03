package io.github.sirgodless.plannedworld.api;

import java.util.List;

/** What a {@link PlotProvider} sees. Everything is read-only and deterministic. */
public interface PlotContext {

	/** The parent (absolute position). */
	PlacedFeature parent();

	FeatureType parentType();

	PlotRequest request();

	/** Plots that are already taken in the parent: fixed children first, then the plots assigned so far. */
	List<Plot> taken();

	long seed();

	/** Random stream of the requesting feature. It does not depend on the order of the requests. */
	Rng rng();

	/** Field by ID. Only fields that {@link PlotProvider#readsFields()} names. */
	FieldGrid field(Id id);

	double groundHeight(double x, double z);

	boolean underwater(double x, double z);

	/** Whether the conditions of the requesting feature hold at the position. */
	boolean conditionsHold(double x, double z);
}
