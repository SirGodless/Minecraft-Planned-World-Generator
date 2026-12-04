package io.github.sirgodless.plannedworld.core.raster;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometry of the 3D overlay without any Minecraft classes: turns outlines (bounds, shapes, plot circles) into runs of
 * sample points near the viewer. The client then lifts every point to the terrain height and draws lines between
 * neighbours. Only what is within {@code range} blocks of the viewer is produced, so a huge feature costs no more than
 * a small one.
 */
public final class OverlayPath {

	private OverlayPath() {
	}

	/**
	 * Samples a path.
	 *
	 * @param points {@code x0, z0, x1, z1, ...}
	 * @param closed whether the last point connects to the first
	 * @param step distance between samples in blocks (at most; segments are split evenly)
	 * @param cx viewer x
	 * @param cz viewer z
	 * @param range samples farther than this from the viewer (horizontally) are dropped
	 * @param maxSamples upper limit of samples over all runs; sampling stops when it is reached
	 * @return runs of {@code x, z} pairs; samples inside a run are neighbours on the path
	 */
	public static List<double[]> sample(float[] points, boolean closed, double step, double cx, double cz, double range, int maxSamples) {
		if (!(step > 0)) {
			throw new IllegalArgumentException("step must be positive: " + step);
		}
		List<double[]> runs = new ArrayList<>();
		int n = points.length / 2;
		if (n == 0) {
			return runs;
		}
		double r2 = range * range;
		List<double[]> current = new ArrayList<>();
		int[] count = {0};
		int segments = closed ? n : n - 1;
		if (n == 1) {
			emit(points[0], points[1], cx, cz, r2, current, runs, count);
			flush(current, runs);
			return runs;
		}
		for (int i = 0; i < segments && count[0] < maxSamples; i++) {
			int j = (i + 1) % n;
			double ax = points[2 * i];
			double az = points[2 * i + 1];
			double bx = points[2 * j];
			double bz = points[2 * j + 1];
			double len = Math.hypot(bx - ax, bz - az);
			int parts = Math.max(1, (int) Math.ceil(len / step));
			// The first sample of a segment is the last one of the previous segment, except for the very first segment
			for (int k = (i == 0 ? 0 : 1); k <= parts && count[0] < maxSamples; k++) {
				double t = (double) k / parts;
				emit(ax + (bx - ax) * t, az + (bz - az) * t, cx, cz, r2, current, runs, count);
			}
		}
		flush(current, runs);
		return runs;
	}

	private static void emit(double x, double z, double cx, double cz, double r2, List<double[]> current, List<double[]> runs, int[] count) {
		double dx = x - cx;
		double dz = z - cz;
		if (dx * dx + dz * dz > r2) {
			flush(current, runs);
			return;
		}
		current.add(new double[] {x, z});
		count[0]++;
	}

	private static void flush(List<double[]> current, List<double[]> runs) {
		if (current.isEmpty()) {
			return;
		}
		double[] run = new double[current.size() * 2];
		for (int i = 0; i < current.size(); i++) {
			run[2 * i] = current.get(i)[0];
			run[2 * i + 1] = current.get(i)[1];
		}
		runs.add(run);
		current.clear();
	}

	/** The four corners of a bounding rectangle as a closed ring. */
	public static float[] rectangle(float minX, float minZ, float maxX, float maxZ) {
		return new float[] {minX, minZ, maxX, minZ, maxX, maxZ, minX, maxZ};
	}

	/** Regular polygon that approximates a circle, as a closed ring. */
	public static float[] circle(float cx, float cz, float radius, int segments) {
		if (segments < 3) {
			throw new IllegalArgumentException("a circle needs at least 3 segments: " + segments);
		}
		float[] out = new float[segments * 2];
		for (int i = 0; i < segments; i++) {
			double a = 2 * Math.PI * i / segments;
			out[2 * i] = (float) (cx + radius * Math.cos(a));
			out[2 * i + 1] = (float) (cz + radius * Math.sin(a));
		}
		return out;
	}

	/** Horizontal distance from a point to the bounds of a feature (zero inside). */
	public static double distanceToBounds(MapFeature f, double x, double z) {
		double dx = Math.max(Math.max(f.minX() - x, 0), x - f.maxX());
		double dz = Math.max(Math.max(f.minZ() - z, 0), z - f.maxZ());
		return Math.hypot(dx, dz);
	}

	/**
	 * Distance from the viewer at which a feature is worth showing: its bounds distance must not exceed {@code range}
	 * (the plot circle is inside the bounds of its feature, or at most a plot radius outside).
	 */
	public static boolean near(MapFeature f, double x, double z, double range) {
		double extra = f.plot() == null ? 0 : f.plot().radius();
		return distanceToBounds(f, x, z) <= range + extra;
	}
}
