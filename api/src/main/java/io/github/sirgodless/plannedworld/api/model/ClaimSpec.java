package io.github.sirgodless.plannedworld.api.model;

/**
 * Space claim of a feature type (design doc, section 22): features with the tag {@code repelsTag} should stay
 * at least {@code distance + distanceFactor * parameter(distanceParam)} blocks away from the geometry
 * of the claim holder. How the affected feature gives way is defined by its own type
 * ({@link ClaimResponse}).
 */
public record ClaimSpec(String repelsTag, double distance, String distanceParam, double distanceFactor) {

	public ClaimSpec {
		if (repelsTag == null || repelsTag.isBlank()) {
			throw new IllegalArgumentException("Tag missing");
		}
		if (!(distance >= 0) || !Double.isFinite(distance) || !Double.isFinite(distanceFactor)) {
			throw new IllegalArgumentException("Invalid distance");
		}
	}

	public static ClaimSpec fixed(String repelsTag, double distance) {
		return new ClaimSpec(repelsTag, distance, null, 0);
	}
}
