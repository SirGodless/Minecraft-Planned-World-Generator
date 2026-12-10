package io.github.sirgodless.plannedworld.api.model;

/**
 * Feature with resolved position. {@code geometry} is absolute. {@code bounds} covers the geometry,
 * the influence radius and all children.
 */
public record PlacedFeature(Feature feature, Geometry geometry, Box bounds, String parentId) {
}
