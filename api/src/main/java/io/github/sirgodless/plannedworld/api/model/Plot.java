package io.github.sirgodless.plannedworld.api.model;

/** Circular plot in absolute world coordinates (design doc, section 8). */
public record Plot(double x, double z, double radius, String kind) {
}
