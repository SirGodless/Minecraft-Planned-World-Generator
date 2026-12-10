package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.model.Geometry.PointGeom;
import java.util.ArrayList;
import java.util.List;

/**
 * Definition of the shape of a plot (design doc, section 39). Internally every plot is a polygon; the definition is kept
 * next to it so that it can be edited: a circle and a rectangle by their numbers, a path by its corners, a blob by its
 * origin, growth speed, seed and target area. A shape that needs no environment gives its outline itself; a blob only
 * has a small seed outline, the plot generator grows the real outline from it.
 */
public sealed interface PlotShape {

	double anchorX();

	double anchorZ();

	PlotShape translated(double dx, double dz);

	/** The outline of the shape; for a blob only the small seed outline at its origin. */
	List<PointGeom> outline();

	/** Whether the outline has to be grown from the environment (blob). */
	default boolean grows() {
		return false;
	}

	record Circle(double x, double z, double radius) implements PlotShape {
		public Circle {
			finite(x, z, radius);
			if (!(radius > 0)) {
				throw new IllegalArgumentException("The radius of a circle has to be positive");
			}
		}

		@Override
		public double anchorX() {
			return x;
		}

		@Override
		public double anchorZ() {
			return z;
		}

		@Override
		public PlotShape translated(double dx, double dz) {
			return new Circle(x + dx, z + dz, radius);
		}

		@Override
		public List<PointGeom> outline() {
			return regular(x, z, radius, Math.max(12, Math.min(96, (int) Math.ceil(radius / 2))));
		}
	}

	/** Rectangle around its center, {@code rotation} in degrees. */
	record Rect(double x, double z, double width, double depth, double rotation) implements PlotShape {
		public Rect {
			finite(x, z, width, depth, rotation);
			if (!(width > 0) || !(depth > 0)) {
				throw new IllegalArgumentException("Width and depth of a rectangle have to be positive");
			}
		}

		@Override
		public double anchorX() {
			return x;
		}

		@Override
		public double anchorZ() {
			return z;
		}

		@Override
		public PlotShape translated(double dx, double dz) {
			return new Rect(x + dx, z + dz, width, depth, rotation);
		}

		@Override
		public List<PointGeom> outline() {
			double a = StrictMath.toRadians(rotation);
			double cos = StrictMath.cos(a);
			double sin = StrictMath.sin(a);
			double hw = width / 2;
			double hd = depth / 2;
			double[][] corners = {{-hw, -hd}, {hw, -hd}, {hw, hd}, {-hw, hd}};
			List<PointGeom> out = new ArrayList<>(4);
			for (double[] c : corners) {
				out.add(new PointGeom(x + c[0] * cos - c[1] * sin, z + c[0] * sin + c[1] * cos));
			}
			return out;
		}
	}

	/** Closed path: the corners in order. */
	record Path(List<PointGeom> points) implements PlotShape {
		public Path {
			if (points.size() < 3) {
				throw new IllegalArgumentException("A path needs at least three corners");
			}
			points = List.copyOf(points);
		}

		@Override
		public double anchorX() {
			return points.get(0).x();
		}

		@Override
		public double anchorZ() {
			return points.get(0).z();
		}

		@Override
		public PlotShape translated(double dx, double dz) {
			return new Path(points.stream().map(p -> new PointGeom(p.x() + dx, p.z() + dz)).toList());
		}

		@Override
		public List<PointGeom> outline() {
			return points;
		}
	}

	/**
	 * Grown shape: starts at the origin and spreads with {@code speed} (relative, 1 is normal) over the area where the
	 * conditions of the plot type hold, until it has {@code size} (target area in blocks squared) or cannot grow any
	 * more. The same values in the same environment always give the same outline.
	 */
	record Blob(double x, double z, double speed, long seed, double size) implements PlotShape {
		public Blob {
			finite(x, z, speed, size);
			if (!(speed > 0) || !(size > 0)) {
				throw new IllegalArgumentException("Speed and size of a blob have to be positive");
			}
		}

		@Override
		public double anchorX() {
			return x;
		}

		@Override
		public double anchorZ() {
			return z;
		}

		@Override
		public PlotShape translated(double dx, double dz) {
			return new Blob(x + dx, z + dz, speed, seed, size);
		}

		@Override
		public List<PointGeom> outline() {
			return regular(x, z, 1, 8);
		}

		@Override
		public boolean grows() {
			return true;
		}
	}

	private static List<PointGeom> regular(double cx, double cz, double r, int n) {
		List<PointGeom> out = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			double a = 2 * StrictMath.PI * i / n;
			out.add(new PointGeom(cx + r * StrictMath.cos(a), cz + r * StrictMath.sin(a)));
		}
		return out;
	}

	private static void finite(double... values) {
		for (double v : values) {
			if (!Double.isFinite(v)) {
				throw new IllegalArgumentException("Value not finite: " + v);
			}
		}
	}
}
