package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;

/**
 * Dependency of a feature type (design doc, section 7): in the same settlement (the closest parent that is not a plot) there
 * has to be a feature of type {@code type}, otherwise the feature is not built.
 */
public record NeedSpec(Id type) {

	public static NeedSpec require(Id type) {
		return new NeedSpec(type);
	}
}
