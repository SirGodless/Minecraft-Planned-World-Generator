package io.github.sirgodless.plannedworld.api.model;

/**
 * Space a feature type needs in its parent (design doc, section 8): a circular plot with a kind that the plot provider of the
 * parent interprets (for example {@code center} or {@code outskirts}), the maximum change of the terrain and the
 * surface block of the plot ({@link Blocks}, 0 for none). The terrain of an active plot is flattened.
 */
public record PlotSpec(String kind, double radius, String radiusParam, double radiusFactor, double maxTerrainChange, int surfaceBlock) {

	public PlotSpec {
		if (kind == null || kind.isBlank()) {
			throw new IllegalArgumentException("Plot kind missing");
		}
		if (!(radius >= 0) || !Double.isFinite(radius) || !Double.isFinite(radiusFactor) || !(maxTerrainChange >= 0)) {
			throw new IllegalArgumentException("Invalid plot values");
		}
	}

	public static PlotSpec of(String kind, double radius, double maxTerrainChange, int surfaceBlock) {
		return new PlotSpec(kind, radius, null, 0, maxTerrainChange, surfaceBlock);
	}

	/** Radius of the plot of this feature: fixed part plus a share of a parameter. */
	public double radiusOf(FeatureType type, Feature feature) {
		return radiusParam == null ? radius : radius + radiusFactor * type.numberParam(feature, radiusParam);
	}
}
