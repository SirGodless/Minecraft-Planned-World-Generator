package io.github.sirgodless.plannedworld.api;

import java.util.Optional;

/**
 * Result of the resolution for one feature (design doc, sections 6 to 9). {@code created}: the core created the feature
 * through a dependency. {@code weight}: product of the weights of the conditions. {@code plot}: reserved plot, if the
 * type has a plot.
 */
public record ResolvedFeature(PlacedFeature placed, Status status, boolean created, double weight, Optional<Plot> plot) {

	/** {@code ACTIVE}: built (possibly with a warning). {@code NOT_GENERATED}: does not exist, only the reason remains. */
	public enum Status { ACTIVE, NOT_GENERATED }

	public boolean active() {
		return status == Status.ACTIVE;
	}
}
