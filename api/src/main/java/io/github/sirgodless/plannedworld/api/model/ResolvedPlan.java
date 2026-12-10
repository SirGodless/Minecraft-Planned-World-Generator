package io.github.sirgodless.plannedworld.api.model;

import java.util.List;
import java.util.Optional;

/**
 * Document after the resolution of conditions and dependencies: the features of the input document plus the features that
 * the core created, each with its status. {@code document} contains all of them, {@code features} is the index over
 * it. Features that could not be created because no plot was free are not part of it (only their message).
 */
public record ResolvedPlan(PlanDocument document, FeatureIndex features, List<ResolvedFeature> all) {

	public ResolvedPlan {
		all = List.copyOf(all);
	}

	public List<ResolvedFeature> active() {
		return all.stream().filter(ResolvedFeature::active).toList();
	}

	public Optional<ResolvedFeature> byId(String id) {
		return all.stream().filter(r -> r.placed().feature().id().equals(id)).findFirst();
	}
}
