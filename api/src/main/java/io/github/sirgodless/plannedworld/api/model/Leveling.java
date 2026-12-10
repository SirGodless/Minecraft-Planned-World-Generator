package io.github.sirgodless.plannedworld.api.model;

/**
 * How a feature levels the plot it stands in (design doc, sections 8 and 39): the terrain under the plot is flattened to
 * its mean height with a soft transition around it, and the surface of the plot gets a block ({@link Blocks}, 0 for none).
 * {@code maxTerrainChange} is the largest change that the type accepts; a hand-placed feature that needs more gets a warning.
 */
public record Leveling(double maxTerrainChange, int surfaceBlock) {

	public Leveling {
		if (!(maxTerrainChange >= 0) || !Double.isFinite(maxTerrainChange)) {
			throw new IllegalArgumentException("Invalid leveling values");
		}
	}
}
