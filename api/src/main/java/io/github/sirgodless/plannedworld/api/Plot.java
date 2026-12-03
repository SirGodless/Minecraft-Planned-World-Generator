package io.github.sirgodless.plannedworld.api;

/** Circular plot in absolute world coordinates (design doc, section 8). */
public record Plot(double x, double z, double radius, String kind) {

	public double distanceTo(Plot o) {
		double dx = x - o.x;
		double dz = z - o.z;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
