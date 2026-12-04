package io.github.sirgodless.plannedworld.core.raster;

import java.util.List;

/**
 * One feature as the map shows it: where, how big, what state. Plain data without Minecraft classes, so it can be
 * encoded for the network ({@link MapFeatures}) and tested. Coordinates are block coordinates as floats (exact enough for
 * a world of some 10 thousand blocks).
 *
 * @param parentId ID of the parent feature, empty for top-level features
 * @param shape {@code x0, z0, x1, z1, ...}; one point for {@link ShapeKind#POINT}
 * @param plot plot of the feature or {@code null}
 * @param messages texts of the messages of the feature (key and arguments), at most {@link MapFeatures#MAX_MESSAGES}
 */
public record MapFeature(
		String id,
		String type,
		String parentId,
		Status status,
		boolean created,
		boolean generated,
		float weight,
		float minX,
		float minZ,
		float maxX,
		float maxZ,
		ShapeKind shapeKind,
		float[] shape,
		MapPlot plot,
		List<String> messages) {

	/** {@code ACTIVE}: built. {@code WARNING}: built, with a message. {@code NOT_GENERATED}: does not exist. */
	public enum Status { ACTIVE, WARNING, NOT_GENERATED }

	public enum ShapeKind { POINT, LINE, POLYGON }

	public record MapPlot(float x, float z, float radius, String kind) {
	}

	public MapFeature {
		messages = List.copyOf(messages);
		shape = shape.clone();
	}

	/** Copy of the shape coordinates (the record is immutable). */
	@Override
	public float[] shape() {
		return shape.clone();
	}

	public int shapePoints() {
		return shape.length / 2;
	}

	/** Whether the point lies inside the bounds of the feature. */
	public boolean boundsContain(double x, double z) {
		return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof MapFeature f && id.equals(f.id) && type.equals(f.type) && parentId.equals(f.parentId)
				&& status == f.status && created == f.created && generated == f.generated && weight == f.weight
				&& minX == f.minX && minZ == f.minZ && maxX == f.maxX && maxZ == f.maxZ && shapeKind == f.shapeKind
				&& java.util.Arrays.equals(shape, f.shape) && java.util.Objects.equals(plot, f.plot) && messages.equals(f.messages);
	}

	@Override
	public int hashCode() {
		return id.hashCode() * 31 + java.util.Arrays.hashCode(shape);
	}
}
