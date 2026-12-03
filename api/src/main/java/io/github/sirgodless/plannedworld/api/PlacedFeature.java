package io.github.sirgodless.plannedworld.api;

/**
 * Feature mit aufgeloester Lage. {@code geometry} ist absolut. {@code bounds} umfasst Geometrie,
 * Einflussradius und alle Kinder.
 */
public record PlacedFeature(Feature feature, Geometry geometry, Box bounds, String parentId) {
}
