package io.github.sirgodless.plannedworld.core.raster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.core.raster.MapFeature.ShapeKind;
import io.github.sirgodless.plannedworld.core.raster.MapGeometry.Hit;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapGeometryTest {

	private static MapFeature feature(String id, ShapeKind kind, float[] shape, float minX, float minZ, float maxX, float maxZ, MapFeature.MapPlot plot) {
		return new MapFeature(id, "t:t", "", MapFeature.Status.ACTIVE, false, false, 1, minX, minZ, maxX, maxZ, kind, shape, plot, List.of());
	}

	private static final MapFeature SQUARE = feature("sq", ShapeKind.POLYGON, new float[] {0, 0, 100, 0, 100, 100, 0, 100}, 0, 0, 100, 100, null);
	private static final MapFeature ROAD = feature("road", ShapeKind.LINE, new float[] {0, 0, 100, 0, 100, 100}, 0, 0, 100, 100, null);
	private static final MapFeature SPOT = feature("spot", ShapeKind.POINT, new float[] {50, 50}, 40, 40, 60, 60, new MapFeature.MapPlot(60, 60, 5, "market"));

	@Test
	void theLevelFollowsTheZoomAndIsClamped() {
		assertEquals(0, MapGeometry.levelFor(0.25));
		assertEquals(0, MapGeometry.levelFor(1));
		assertEquals(0, MapGeometry.levelFor(1.9));
		assertEquals(1, MapGeometry.levelFor(2));
		assertEquals(3, MapGeometry.levelFor(9));
		assertEquals(PlanRaster.MAX_LEVEL, MapGeometry.levelFor(100000));
		assertEquals(0, MapGeometry.levelFor(Double.NaN));
	}

	@Test
	void segmentDistanceAndPolygons() {
		assertEquals(5, MapGeometry.distanceToSegment(5, 5, 0, 0, 10, 0), 1e-9);
		assertEquals(5, MapGeometry.distanceToSegment(15, 0, 0, 0, 10, 0), 1e-9);
		assertEquals(3, MapGeometry.distanceToSegment(3, 4, 0, 0, 0, 0), 1e-9 + 2.0, "a zero length segment is a point");
		assertTrue(GeometryMath.insideRing(SQUARE.shape(), 50, 50));
		assertFalse(GeometryMath.insideRing(SQUARE.shape(), 150, 50));
		float[] l = {0, 0, 10, 0, 10, 10, 5, 10, 5, 5, 0, 5};
		assertTrue(GeometryMath.insideRing(l, 2, 2));
		assertFalse(GeometryMath.insideRing(l, 2, 8), "the notch of the L shape");
	}

	@Test
	void hitsByShapePlotAndBounds() {
		assertEquals(Hit.SHAPE, MapGeometry.hit(SQUARE, 50, 50, 1));
		assertEquals(Hit.NONE, MapGeometry.hit(SQUARE, 150, 50, 1));
		// Road: close to the line is a hit, the inside of the bounds is only the bounds
		assertEquals(Hit.SHAPE, MapGeometry.hit(ROAD, 50, 2, 3));
		assertEquals(Hit.BOUNDS, MapGeometry.hit(ROAD, 20, 80, 3));
		// A point with plot
		assertEquals(Hit.SHAPE, MapGeometry.hit(SPOT, 51, 51, 3));
		assertEquals(Hit.PLOT, MapGeometry.hit(SPOT, 63, 60, 1));
		assertEquals(Hit.BOUNDS, MapGeometry.hit(SPOT, 42, 42, 1));
		// A click slightly outside the bounds still hits a point (tolerance)
		assertEquals(Hit.SHAPE, MapGeometry.hit(feature("p", ShapeKind.POINT, new float[] {0, 0}, 0, 0, 0, 0, null), 2, 2, 4));
	}

	@Test
	void atSortsTheMostSpecificFirst() {
		List<MapFeature> all = List.of(SQUARE, ROAD, SPOT);
		List<MapFeature> found = MapGeometry.at(all, 50, 50, 2);
		// spot (shape hit, small) before the square (shape hit, large); the road only touches with its bounds
		assertEquals(List.of("spot", "sq", "road"), found.stream().map(MapFeature::id).toList());
		assertEquals(List.of(), MapGeometry.at(all, 500, 500, 2));
	}

	@Test
	void theAnchor() {
		assertEquals(50, MapGeometry.anchor(SQUARE)[0]);
		assertEquals(0, MapGeometry.anchor(ROAD)[0]);
		assertEquals(50, MapGeometry.anchor(SPOT)[1]);
	}
}
