package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;

/**
 * Dependency of a feature type (design doc, section 7): in the same parent there has to be a feature of
 * type {@code type}. With {@code createIfMissing} the core creates it as a normal generated child if it is
 * missing, otherwise the feature is not built.
 */
public record NeedSpec(Id type, boolean createIfMissing) {

	public static NeedSpec createIfMissing(Id type) {
		return new NeedSpec(type, true);
	}

	public static NeedSpec require(Id type) {
		return new NeedSpec(type, false);
	}
}
