package io.github.sirgodless.plannedworld.api;

import java.util.ArrayList;
import java.util.List;

/** Abstaende zwischen Geometrien in Bloecken. Nur Grundrechenarten und Wurzel, damit das Ergebnis ueberall gleich ist. */
public final class GeometryMath {

	private GeometryMath() {
	}

	/** Linienstueck von (ax, az) nach (bx, bz). */
	public record Segment(double ax, double az, double bx, double bz) {
	}

	/** Naechster Punkt auf einem Linienstueck: Parameter {@code t} (0 bis 1) und Abstand. */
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

	/** Alle Linienstuecke einer Geometrie. Ein Punkt ist ein Stueck der Laenge null, ein Polygon ist geschlossen. */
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

	/** Kleinster Abstand zwischen zwei Geometrien, 0 bei Schnitt oder Enthaltensein. */
	public static double distance(Geometry a, Geometry b) {
		if (insidePolygon(a, firstPoint(b)) || insidePolygon(b, firstPoint(a))) {
			return 0;
		}
		double best = Double.MAX_VALUE;
		for (Segment s : segments(a)) {
			for (Segment t : segments(b)) {
				best = Math.min(best, segmentDistance(s, t));
			}
		}
		return best;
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
