package io.github.sirgodless.plannedworld.api.math;

import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import java.util.ArrayList;
import java.util.List;

/** Distances between geometries in blocks. Only basic arithmetic and square roots, so the result is the same everywhere. */
public final class GeometryMath {

	private GeometryMath() {
	}

	/** Line segment from (ax, az) to (bx, bz). */
	public record Segment(double ax, double az, double bx, double bz) {
	}

	/** Nearest point on a line segment: parameter {@code t} (0 to 1) and distance. */
	public record Nearest(double t, double distance) {
	}

	public static Nearest nearestOnSegment(double px, double pz, double ax, double az, double bx, double bz) {
		double dx = bx - ax;
		double dz = bz - az;
		double len2 = dx * dx + dz * dz;
		double t = len2 == 0 ? 0 : ((px - ax) * dx + (pz - az) * dz) / len2;
		t = Math.min(1, Math.max(0, t));
		double cx = ax + t * dx;
		double cz = az + t * dz;
		double ex = px - cx;
		double ez = pz - cz;
		return new Nearest(t, Math.sqrt(ex * ex + ez * ez));
	}

	/** All line segments of a geometry. A point is a segment of length zero, a polygon is closed. */
	public static List<Segment> segments(Geometry g) {
		List<Segment> out = new ArrayList<>();
		switch (g) {
			case Geometry.PointGeom p -> out.add(new Segment(p.x(), p.z(), p.x(), p.z()));
			case Geometry.Polyline l -> {
				List<Geometry.Vertex> v = l.vertices();
				for (int i = 0; i + 1 < v.size(); i++) {
					out.add(new Segment(v.get(i).x(), v.get(i).z(), v.get(i + 1).x(), v.get(i + 1).z()));
				}
			}
			case Geometry.Polygon pg -> {
				List<Geometry.PointGeom> r = pg.ring();
				for (int i = 0; i < r.size(); i++) {
					Geometry.PointGeom a = r.get(i);
					Geometry.PointGeom b = r.get((i + 1) % r.size());
					out.add(new Segment(a.x(), a.z(), b.x(), b.z()));
				}
			}
		}
		return out;
	}

	/** Smallest distance between two geometries, 0 on intersection or containment. */
	public static double distance(Geometry a, Geometry b) {
		if (insidePolygon(a, firstPoint(b)) || insidePolygon(b, firstPoint(a))) {
			return 0;
		}
		List<Segment> sa = segments(a);
		List<Segment> sb = segments(b);
		int n = sb.size();
		double[] minX = new double[n];
		double[] maxX = new double[n];
		double[] minZ = new double[n];
		double[] maxZ = new double[n];
		for (int i = 0; i < n; i++) {
			Segment t = sb.get(i);
			minX[i] = Math.min(t.ax(), t.bx());
			maxX[i] = Math.max(t.ax(), t.bx());
			minZ[i] = Math.min(t.az(), t.bz());
			maxZ[i] = Math.max(t.az(), t.bz());
		}
		double best = Double.MAX_VALUE;
		// Segment pairs whose boxes are farther apart than the best distance so far cannot improve it. The small margin keeps
		// the result identical to the plain minimum over all pairs.
		double limit = Double.MAX_VALUE;
		for (Segment s : sa) {
			double sMinX = Math.min(s.ax(), s.bx());
			double sMaxX = Math.max(s.ax(), s.bx());
			double sMinZ = Math.min(s.az(), s.bz());
			double sMaxZ = Math.max(s.az(), s.bz());
			for (int i = 0; i < n; i++) {
				double gx = Math.max(0, Math.max(sMinX - maxX[i], minX[i] - sMaxX));
				double gz = Math.max(0, Math.max(sMinZ - maxZ[i], minZ[i] - sMaxZ));
				if (gx * gx + gz * gz > limit) {
					continue;
				}
				double d = segmentDistance(s, sb.get(i));
				if (d < best) {
					best = d;
					if (best == 0) {
						return 0;
					}
					double m = best + 1e-6;
					limit = m * m;
				}
			}
		}
		return best;
	}

	/** Whether the point lies inside the geometry. Only polygons contain points (even-odd rule); everything else is false. */
	public static boolean contains(Geometry g, double x, double z) {
		return insidePolygon(g, new double[] {x, z});
	}

	/** Even-odd test for a closed ring stored as {@code x0, z0, x1, z1, ...}. */
	public static boolean insideRing(float[] ring, double x, double z) {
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
	 * Whether two edges of the ring cross each other (proper crossings; edges that only touch at their ends or share a vertex
	 * do not count). A grid over the edges keeps the test close to linear for rings with many points.
	 */
	public static boolean selfIntersects(Geometry.Polygon polygon) {
		List<Segment> segs = segments(polygon);
		int n = segs.size();
		if (n < 4) {
			return false;
		}
		Box box = polygon.bounds();
		double total = 0;
		for (Segment s : segs) {
			total += Math.hypot(s.bx() - s.ax(), s.bz() - s.az());
		}
		double cell = Math.max(total / n * 2, Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) / 4096);
		if (!(cell > 0)) {
			return false;
		}
		java.util.Map<Long, List<Integer>> grid = new java.util.HashMap<>();
		for (int i = 0; i < n; i++) {
			Segment s = segs.get(i);
			long x0 = (long) Math.floor((Math.min(s.ax(), s.bx()) - box.minX()) / cell);
			long x1 = (long) Math.floor((Math.max(s.ax(), s.bx()) - box.minX()) / cell);
			long z0 = (long) Math.floor((Math.min(s.az(), s.bz()) - box.minZ()) / cell);
			long z1 = (long) Math.floor((Math.max(s.az(), s.bz()) - box.minZ()) / cell);
			for (long x = x0; x <= x1; x++) {
				for (long z = z0; z <= z1; z++) {
					grid.computeIfAbsent(x * 1_000_003L + z, k -> new java.util.ArrayList<>()).add(i);
				}
			}
		}
		java.util.Set<Long> tested = new java.util.HashSet<>();
		for (List<Integer> bucket : grid.values()) {
			for (int p = 0; p < bucket.size(); p++) {
				for (int q = p + 1; q < bucket.size(); q++) {
					int i = bucket.get(p);
					int j = bucket.get(q);
					int lo = Math.min(i, j);
					int hi = Math.max(i, j);
					if (hi - lo == 1 || (lo == 0 && hi == n - 1)) {
						continue; // neighbours share a vertex
					}
					if (tested.add((long) lo * n + hi) && properlyCross(segs.get(lo), segs.get(hi))) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static double[] firstPoint(Geometry g) {
		return switch (g) {
			case Geometry.PointGeom p -> new double[] {p.x(), p.z()};
			case Geometry.Polyline l -> new double[] {l.vertices().get(0).x(), l.vertices().get(0).z()};
			case Geometry.Polygon pg -> new double[] {pg.ring().get(0).x(), pg.ring().get(0).z()};
		};
	}

	private static boolean insidePolygon(Geometry g, double[] p) {
		if (!(g instanceof Geometry.Polygon pg)) {
			return false;
		}
		boolean in = false;
		List<Geometry.PointGeom> r = pg.ring();
		for (int i = 0, j = r.size() - 1; i < r.size(); j = i++) {
			double xi = r.get(i).x();
			double zi = r.get(i).z();
			double xj = r.get(j).x();
			double zj = r.get(j).z();
			if ((zi > p[1]) != (zj > p[1]) && p[0] < (xj - xi) * (p[1] - zi) / (zj - zi) + xi) {
				in = !in;
			}
		}
		return in;
	}

	private static double segmentDistance(Segment s, Segment t) {
		if (properlyCross(s, t)) {
			return 0;
		}
		double d = nearestOnSegment(s.ax(), s.az(), t.ax(), t.az(), t.bx(), t.bz()).distance();
		d = Math.min(d, nearestOnSegment(s.bx(), s.bz(), t.ax(), t.az(), t.bx(), t.bz()).distance());
		d = Math.min(d, nearestOnSegment(t.ax(), t.az(), s.ax(), s.az(), s.bx(), s.bz()).distance());
		return Math.min(d, nearestOnSegment(t.bx(), t.bz(), s.ax(), s.az(), s.bx(), s.bz()).distance());
	}

	private static boolean properlyCross(Segment s, Segment t) {
		double d1 = orient(t.ax(), t.az(), t.bx(), t.bz(), s.ax(), s.az());
		double d2 = orient(t.ax(), t.az(), t.bx(), t.bz(), s.bx(), s.bz());
		double d3 = orient(s.ax(), s.az(), s.bx(), s.bz(), t.ax(), t.az());
		double d4 = orient(s.ax(), s.az(), s.bx(), s.bz(), t.bx(), t.bz());
		return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
	}

	private static double orient(double ax, double az, double bx, double bz, double cx, double cz) {
		return (bx - ax) * (cz - az) - (bz - az) * (cx - ax);
	}
}
