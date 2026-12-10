package io.github.sirgodless.plannedworld.base.settlement;

import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

/** Shared geometry of plots: the level to which a plot is flattened and the width of its transition. */
final class Plots {

	private Plots() {
	}

	/** Points around a plot used to measure the terrain. */
	static final int SAMPLES = 8;

	/** Width of the transition outside a plot of the given radius (or the radius of a circle with the same area). */
	static double bank(double radius) {
		return Math.max(4, 0.6 * radius);
	}

	/** Radius of the circle that has the area of the polygon. */
	static double equivalentRadius(Geometry.Polygon p) {
		double s = 0;
		List<Geometry.PointGeom> r = p.ring();
		for (int i = 0; i < r.size(); i++) {
			Geometry.PointGeom a = r.get(i);
			Geometry.PointGeom b = r.get((i + 1) % r.size());
			s += a.x() * b.z() - b.x() * a.z();
		}
		return Math.sqrt(Math.abs(s) / 2 / Math.PI);
	}

	/** Where the terrain of a plot is measured: the middle and {@link #SAMPLES} points of the outline, evenly spread over its vertices. */
	static List<double[]> samples(Geometry.Polygon plot, double[] middle) {
		List<double[]> out = new ArrayList<>();
		out.add(middle);
		List<Geometry.PointGeom> ring = plot.ring();
		for (int i = 0; i < SAMPLES; i++) {
			Geometry.PointGeom v = ring.get(i * ring.size() / SAMPLES);
			out.add(new double[] {v.x(), v.z()});
		}
		return out;
	}

	/** Block height of the flattened plot: the rounded mean of the ground at the sample points. */
	static int level(DoubleBinaryOperator ground, List<double[]> samples) {
		double sum = 0;
		for (double[] s : samples) {
			sum += ground.applyAsDouble(s[0], s[1]);
		}
		return (int) Math.round(sum / samples.size());
	}

	/** Greatest distance of the ground from the level at the sample points. */
	static double deviation(DoubleBinaryOperator ground, List<double[]> samples, int level) {
		double d = 0;
		for (double[] s : samples) {
			d = Math.max(d, Math.abs(ground.applyAsDouble(s[0], s[1]) - level));
		}
		return d;
	}

	/** Distance from the point to the outline of the polygon. */
	static double distanceToOutline(Geometry.Polygon plot, double x, double z) {
		double best = Double.MAX_VALUE;
		List<Geometry.PointGeom> r = plot.ring();
		for (int i = 0; i < r.size(); i++) {
			Geometry.PointGeom a = r.get(i);
			Geometry.PointGeom b = r.get((i + 1) % r.size());
			best = Math.min(best, GeometryMath.nearestOnSegment(x, z, a.x(), a.z(), b.x(), b.z()).distance());
		}
		return best;
	}
}
