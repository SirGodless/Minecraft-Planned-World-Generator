package io.github.sirgodless.plannedworld.api.model;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Position of a feature in block coordinates. For children relative to the anchor of the parent, except areas (world coordinates). */
public sealed interface Geometry {

	/** First point of the geometry, reference point for children. */
	double anchorX();

	double anchorZ();

	Geometry translated(double dx, double dz);

	/**
	 * Absolute position of a feature whose parent has the anchor ({@code dx}, {@code dz}): points and lines lie relative to
	 * the anchor of their parent, areas (landforms, plots) always use world coordinates.
	 */
	static Geometry worldAbsolute(Geometry g, double dx, double dz) {
		return g instanceof Polygon ? g : g.translated(dx, dz);
	}

	/** Bounding rectangle. */
	Box bounds();

	record PointGeom(double x, double z) implements Geometry {
		public PointGeom {
			finite(x, z);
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
		public Geometry translated(double dx, double dz) {
			return new PointGeom(x + dx, z + dz);
		}

		@Override
		public Box bounds() {
			return new Box(x, z, x, z);
		}
	}

	/** Point with attributes, for example {@code width}. */
	record Vertex(double x, double z, Map<String, Double> attributes) {
		public Vertex {
			finite(x, z);
			TreeMap<String, Double> copy = new TreeMap<>(attributes);
			for (double v : copy.values()) {
				finite(v);
			}
			attributes = java.util.Collections.unmodifiableSortedMap(copy);
		}

		public Vertex(double x, double z) {
			this(x, z, Map.of());
		}
	}

	record Polyline(List<Vertex> vertices) implements Geometry {
		public Polyline {
			if (vertices.isEmpty()) {
				throw new IllegalArgumentException("Line without points");
			}
			vertices = List.copyOf(vertices);
		}

		@Override
		public double anchorX() {
			return vertices.get(0).x();
		}

		@Override
		public double anchorZ() {
			return vertices.get(0).z();
		}

		@Override
		public Geometry translated(double dx, double dz) {
			return new Polyline(vertices.stream().map(v -> new Vertex(v.x() + dx, v.z() + dz, v.attributes())).toList());
		}

		@Override
		public Box bounds() {
			return boundsOf(vertices.stream().mapToDouble(Vertex::x).toArray(), vertices.stream().mapToDouble(Vertex::z).toArray());
		}
	}

	/**
	 * Closed outline. A plot also keeps the definition of its shape ({@code shape}, may be {@code null}); the ring is
	 * then the outline of it (for a blob first only the seed, after the resolution the grown outline).
	 */
	record Polygon(List<PointGeom> ring, PlotShape shape) implements Geometry {
		public Polygon {
			if (ring.size() < 3) {
				throw new IllegalArgumentException("Polygon needs at least 3 points");
			}
			ring = List.copyOf(ring);
		}

		public Polygon(List<PointGeom> ring) {
			this(ring, null);
		}

		/** Polygon of a shape definition (for a blob the seed outline). */
		public static Polygon of(PlotShape shape) {
			return new Polygon(shape.outline(), shape);
		}

		/** The same shape with another outline (the grown outline of a blob). */
		public Polygon withRing(List<PointGeom> newRing) {
			return new Polygon(newRing, shape);
		}

		/** The origin of the shape definition of a plot (its middle), otherwise the first vertex. */
		@Override
		public double anchorX() {
			return shape != null ? shape.anchorX() : ring.get(0).x();
		}

		@Override
		public double anchorZ() {
			return shape != null ? shape.anchorZ() : ring.get(0).z();
		}

		@Override
		public Geometry translated(double dx, double dz) {
			return new Polygon(ring.stream().map(p -> new PointGeom(p.x() + dx, p.z() + dz)).toList(),
					shape == null ? null : shape.translated(dx, dz));
		}

		@Override
		public Box bounds() {
			return boundsOf(ring.stream().mapToDouble(PointGeom::x).toArray(), ring.stream().mapToDouble(PointGeom::z).toArray());
		}
	}

	private static Box boundsOf(double[] xs, double[] zs) {
		double minX = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < xs.length; i++) {
			minX = Math.min(minX, xs[i]);
			maxX = Math.max(maxX, xs[i]);
			minZ = Math.min(minZ, zs[i]);
			maxZ = Math.max(maxZ, zs[i]);
		}
		return new Box(minX, minZ, maxX, maxZ);
	}

	private static void finite(double... values) {
		for (double v : values) {
			if (!Double.isFinite(v)) {
				throw new IllegalArgumentException("Coordinate not finite: " + v);
			}
		}
	}
}
