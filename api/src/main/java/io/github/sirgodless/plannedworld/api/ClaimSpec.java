package io.github.sirgodless.plannedworld.api;

/**
 * Raumanspruch eines Feature-Typs (Entwurf, Abschnitt 22): Features mit dem Tag {@code repelsTag} sollen
 * mindestens {@code distance + distanceFactor * Parameter(distanceParam)} Bloecke von der Geometrie
 * des Anspruchsinhabers entfernt bleiben. Wie das betroffene Feature ausweicht, legt sein eigener Typ fest
 * ({@link ClaimResponse}).
 */
public record ClaimSpec(String repelsTag, double distance, String distanceParam, double distanceFactor) {

	public ClaimSpec {
		if (repelsTag == null || repelsTag.isBlank()) {
			throw new IllegalArgumentException("Tag fehlt");
		}
		if (!(distance >= 0) || !Double.isFinite(distance) || !Double.isFinite(distanceFactor)) {
			throw new IllegalArgumentException("Abstand ungueltig");
		}
	}

	public static ClaimSpec fixed(String repelsTag, double distance) {
		return new ClaimSpec(repelsTag, distance, null, 0);
	}
}
