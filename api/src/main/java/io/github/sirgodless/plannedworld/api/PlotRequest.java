package io.github.sirgodless.plannedworld.api;

/** Request of a feature to its parent for a plot. {@code radius} is the radius of the footprint in blocks. */
public record PlotRequest(String featureId, Id type, PlotSpec spec, double radius) {
}
