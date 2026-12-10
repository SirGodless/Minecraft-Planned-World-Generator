package io.github.sirgodless.plannedworld.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class GeometryMathTest {

	private static Geometry.Polygon ring(double... xz) {
		List<Geometry.PointGeom> r = new ArrayList<>();
		for (int i = 0; i < xz.length; i += 2) {
			r.add(new Geometry.PointGeom(xz[i], xz[i + 1]));
		}
		return new Geometry.Polygon(r);
	}

	/** A wavy circle without self-intersections. */
	private static Geometry.Polygon blob(int vertices, double cx, double cz, double radius) {
		List<Geometry.PointGeom> r = new ArrayList<>();
		for (int i = 0; i < vertices; i++) {
			double a = 2 * Math.PI * i / vertices;
			double rr = radius * (1 + 0.2 * Math.sin(5 * a) + 0.05 * Math.sin(23 * a));
			r.add(new Geometry.PointGeom(cx + rr * Math.cos(a), cz + rr * Math.sin(a)));
		}
		return new Geometry.Polygon(r);
	}

	@Test
	void polygonsContainPointsByTheEvenOddRule() {
		Geometry.Polygon l = ring(0, 0, 10, 0, 10, 4, 4, 4, 4, 10, 0, 10);
		assertTrue(GeometryMath.contains(l, 2, 2));
		assertTrue(GeometryMath.contains(l, 8, 2));
		assertTrue(GeometryMath.contains(l, 2, 8));
		assertFalse(GeometryMath.contains(l, 8, 8), "the notch of the L shape");
		assertFalse(GeometryMath.contains(l, -1, 5));
		assertFalse(GeometryMath.contains(new Geometry.PointGeom(1, 1), 1, 1), "only polygons contain points");
	}

	@Test
	void theDistanceMatchesTheMinimumOverAllPairsOfEndpointsAndEdges() {
		Random rnd = new Random(7);
		for (int round = 0; round < 20; round++) {
			Geometry.Polygon a = blob(40 + rnd.nextInt(60), 0, 0, 100 + rnd.nextInt(50));
			Geometry.Polygon b = blob(40 + rnd.nextInt(60), 400 + rnd.nextInt(200), rnd.nextInt(300) - 150, 60 + rnd.nextInt(40));
			double expected = Double.MAX_VALUE;
			for (GeometryMath.Segment s : GeometryMath.segments(a)) {
				for (GeometryMath.Segment t : GeometryMath.segments(b)) {
					expected = Math.min(expected, GeometryMath.nearestOnSegment(s.ax(), s.az(), t.ax(), t.az(), t.bx(), t.bz()).distance());
					expected = Math.min(expected, GeometryMath.nearestOnSegment(s.bx(), s.bz(), t.ax(), t.az(), t.bx(), t.bz()).distance());
					expected = Math.min(expected, GeometryMath.nearestOnSegment(t.ax(), t.az(), s.ax(), s.az(), s.bx(), s.bz()).distance());
					expected = Math.min(expected, GeometryMath.nearestOnSegment(t.bx(), t.bz(), s.ax(), s.az(), s.bx(), s.bz()).distance());
				}
			}
			assertEquals(expected, GeometryMath.distance(a, b), 0, "round " + round);
		}
	}

	@Test
	void theDistanceIsZeroForOverlapAndContainment() {
		Geometry.Polygon big = ring(0, 0, 100, 0, 100, 100, 0, 100);
		assertEquals(0, GeometryMath.distance(big, new Geometry.PointGeom(50, 50)));
		assertEquals(0, GeometryMath.distance(big, ring(50, 50, 150, 50, 150, 150, 50, 150)));
		assertEquals(30, GeometryMath.distance(big, new Geometry.PointGeom(130, 50)), 1e-9);
	}

	@Test
	void bigRingsAreFast() {
		Geometry.Polygon a = blob(6000, 0, 0, 1000);
		Geometry.Polygon b = blob(6000, 5000, 0, 1000);
		long t = System.nanoTime();
		double d = GeometryMath.distance(a, b);
		long ms = (System.nanoTime() - t) / 1_000_000;
		assertTrue(d > 2500 && d < 3500, "distance " + d);
		assertTrue(ms < 2000, "took " + ms + " ms");
	}

	@Test
	void selfIntersectionIsFoundAndSimpleRingsPass() {
		assertFalse(GeometryMath.selfIntersects(ring(0, 0, 10, 0, 10, 10, 0, 10)));
		assertTrue(GeometryMath.selfIntersects(ring(0, 0, 10, 10, 10, 0, 0, 10)), "bow tie");
		assertFalse(GeometryMath.selfIntersects(ring(0, 0, 10, 0, 10, 4, 4, 4, 4, 10, 0, 10)), "concave but simple");
		assertFalse(GeometryMath.selfIntersects(blob(5000, 0, 0, 1000)));
		assertFalse(GeometryMath.selfIntersects(ring(0, 0, 4, 0, 4, 4)), "a triangle");
		// two vertices of a big ring swapped: the ring crosses itself
		List<Geometry.PointGeom> r = new ArrayList<>(blob(2000, 0, 0, 1000).ring());
		Geometry.PointGeom tmp = r.get(500);
		r.set(500, r.get(1500));
		r.set(1500, tmp);
		assertTrue(GeometryMath.selfIntersects(new Geometry.Polygon(r)));
	}
}
