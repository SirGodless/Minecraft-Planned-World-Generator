package io.github.sirgodless.plannedworld.api;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Lage eines Features in Blockkoordinaten. Bei Kindern relativ zum Anker des Elternteils. */
public sealed interface Geometry {

	/** Erster Punkt der Geometrie, Bezugspunkt fuer Kinder. */
	double anchorX();

	double anchorZ();

	Geometry translated(double dx, double dz);

	/** Umschliessendes Rechteck. */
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

	/** Punkt mit Attributen, zum Beispiel {@code width}. */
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
				throw new IllegalArgumentException("Linie ohne Punkte");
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

	record Polygon(List<PointGeom> ring) implements Geometry {
		public Polygon {
			if (ring.size() < 3) {
				throw new IllegalArgumentException("Polygon braucht mindestens 3 Punkte");
			}
			ring = List.copyOf(ring);
		}

		@Override
		public double anchorX() {
			return ring.get(0).x();
		}

		@Override
		public double anchorZ() {
			return ring.get(0).z();
		}

		@Override
		public Geometry translated(double dx, double dz) {
			return new Polygon(ring.stream().map(p -> new PointGeom(p.x() + dx, p.z() + dz)).toList());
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
				throw new IllegalArgumentException("Koordinate nicht endlich: " + v);
			}
		}
	}
}
