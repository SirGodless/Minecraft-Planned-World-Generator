package io.github.sirgodless.plannedworld.core.raster;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Geometry of the map view without any UI classes: zoom level choice and picking of features. */
public final class MapGeometry {

	/** How a position relates to a feature; the order is the priority when several features are hit. */
	public enum Hit { SHAPE, PLOT, BOUNDS, NONE }

	private MapGeometry() {
	}

	/**
	 * Tile level for a zoom of {@code blocksPerPixel} (blocks per screen pixel): the coarsest level whose pixels are not
	 * larger than a screen pixel, so tiles are never magnified by more than 2x while zooming out.
	 */
	public static int levelFor(double blocksPerPixel) {
		if (!(blocksPerPixel > 1)) {
			return 0;
		}
		int l = (int) Math.floor(Math.log(blocksPerPixel) / Math.log(2) + 1e-9);
		return Math.max(0, Math.min(PlanRaster.MAX_LEVEL, l));
	}

	/** Distance from the point to the segment between (ax, az) and (bx, bz). */
	public static double distanceToSegment(double px, double pz, double ax, double az, double bx, double bz) {
		double dx = bx - ax;
		double dz = bz - az;
		double len2 = dx * dx + dz * dz;
		double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / len2));
		double cx = ax + t * dx;
		double cz = az + t * dz;
		return Math.hypot(px - cx, pz - cz);
	}

	/** Even-odd test for a closed ring {@code x0, z0, x1, z1, ...}. */
	public static boolean inPolygon(float[] ring, double x, double z) {
		boolean in = false;
		int n = ring.length / 2;
		for (int i = 0, j = n - 1; i < n; j = i++) {
			double xi = ring[2 * i];
			double zi = ring[2 * i + 1];
			double xj = ring[2 * j];
			double zj = ring[2 * j + 1];
			if ((zi > z) != (zj > z) && x < (xj - xi) * (z - zi) / (zj - zi) + xi) {
				in = !in;
			}
		}
		return in;
	}

	/**
	 * How the position (x, z) is related to the feature. {@code tolerance}: how far in blocks a click may miss a point or a
	 * line (a few screen pixels times the zoom).
	 */
	public static Hit hit(MapFeature f, double x, double z, double tolerance) {
		MapFeature.MapPlot p = f.plot();
		boolean inPlot = p != null && Math.hypot(x - p.x(), z - p.z()) <= Math.max(p.radius(), tolerance);
		if (!inPlot && !boundsNear(f, x, z, tolerance)) {
			return Hit.NONE;
		}
		float[] s = f.shape();
		switch (f.shapeKind()) {
			case POINT -> {
				if (Math.hypot(x - s[0], z - s[1]) <= tolerance) {
					return Hit.SHAPE;
				}
			}
			case LINE -> {
				for (int i = 0; i + 3 < s.length; i += 2) {
					if (distanceToSegment(x, z, s[i], s[i + 1], s[i + 2], s[i + 3]) <= tolerance) {
						return Hit.SHAPE;
					}
				}
			}
			case POLYGON -> {
				if (inPolygon(s, x, z)) {
					return Hit.SHAPE;
				}
				int n = s.length / 2;
				for (int i = 0; i < n; i++) {
					int j = (i + 1) % n;
					if (distanceToSegment(x, z, s[2 * i], s[2 * i + 1], s[2 * j], s[2 * j + 1]) <= tolerance) {
						return Hit.SHAPE;
					}
				}
			}
		}
		if (inPlot) {
			return Hit.PLOT;
		}
		return f.boundsContain(x, z) ? Hit.BOUNDS : Hit.NONE;
	}

	private static boolean boundsNear(MapFeature f, double x, double z, double tol) {
		return x >= f.minX() - tol && x <= f.maxX() + tol && z >= f.minZ() - tol && z <= f.maxZ() + tol;
	}

	/** Area of the bounds, to sort hits (the smallest feature is the most specific). */
	public static double boundsArea(MapFeature f) {
		return (double) (f.maxX() - f.minX()) * (f.maxZ() - f.minZ());
	}

	/** Features at the position, most specific first: by kind of hit, then by size of the bounds, then by ID. */
	public static List<MapFeature> at(List<MapFeature> features, double x, double z, double tolerance) {
		record Found(MapFeature f, Hit hit) {
		}
		List<Found> found = new ArrayList<>();
		for (MapFeature f : features) {
			Hit h = hit(f, x, z, tolerance);
			if (h != Hit.NONE) {
				found.add(new Found(f, h));
			}
		}
		found.sort(Comparator.<Found>comparingInt(a -> a.hit().ordinal())
				.thenComparingDouble(a -> boundsArea(a.f()))
				.thenComparing(a -> a.f().id()));
		return found.stream().map(Found::f).toList();
	}

	/** Point of the feature that serves as its position (teleport target, label): first shape point, for polygons the center of the bounds. */
	public static double[] anchor(MapFeature f) {
		float[] s = f.shape();
		return switch (f.shapeKind()) {
			case POINT, LINE -> new double[] {s[0], s[1]};
			case POLYGON -> new double[] {(f.minX() + f.maxX()) / 2.0, (f.minZ() + f.maxZ()) / 2.0};
		};
	}
}
