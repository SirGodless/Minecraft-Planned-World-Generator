package io.github.sirgodless.plannedworld.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.core.Fixtures;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GridIndexTest {

	private static List<String> ids(List<PlacedFeature> l) {
		return l.stream().map(p -> p.feature().id()).toList();
	}

	@Test
	void childPositionIsRelativeToTheParentAnchor() {
		GridIndex idx = GridIndex.build(Fixtures.sampleDocument(), Fixtures.testRegistry());
		PlacedFeature smith = idx.byId("smith-1").orElseThrow();
		Geometry.PointGeom p = (Geometry.PointGeom) smith.geometry();
		assertEquals(1030, p.x());
		assertEquals(980, p.z());
		assertEquals("village-1", smith.parentId());
	}

	@Test
	void movingTheParentMovesTheChild() {
		PlanDocument doc = Fixtures.sampleDocument();
		List<Feature> moved = new ArrayList<>();
		for (Feature f : doc.features()) {
			moved.add(f.id().equals("village-1") ? f.withGeometry(new Geometry.PointGeom(-500, 0)) : f);
		}
		GridIndex idx = GridIndex.build(doc.withFeatures(moved), Fixtures.testRegistry());
		Geometry.PointGeom p = (Geometry.PointGeom) idx.byId("smith-1").orElseThrow().geometry();
		assertEquals(-470, p.x());
		assertEquals(-20, p.z());
	}

	@Test
	void boundsIncludeInfluenceRadiusAndChildren() {
		GridIndex idx = GridIndex.build(Fixtures.sampleDocument(), Fixtures.testRegistry());
		Box b = idx.byId("village-1").orElseThrow().bounds();
		assertTrue(b.contains(1000 - 200, 1000 - 200));
		assertTrue(b.contains(1000 + 200, 1000 + 200));
		Box river = idx.byId("river-1").orElseThrow().bounds();
		assertEquals(-1050, river.minX());
		assertEquals(2550, river.maxX());
	}

	@Test
	void queryFindsOnlyIntersectingFeaturesInIdOrder() {
		GridIndex idx = GridIndex.build(Fixtures.sampleDocument(), Fixtures.testRegistry());
		assertEquals(List.of("river-1", "smith-1", "village-1"), ids(idx.query(new Box(900, 700, 1100, 1100))));
		assertEquals(List.of("village-2"), ids(idx.query(new Box(-3100, 400, -3000, 600))));
		assertTrue(idx.query(new Box(8000, 8000, 8100, 8100)).isEmpty());
	}

	@Test
	void resultsDoNotDependOnInsertionOrder() {
		PlanDocument doc = Fixtures.sampleDocument();
		List<Feature> reversed = new ArrayList<>(doc.features());
		java.util.Collections.reverse(reversed);
		GridIndex a = GridIndex.build(doc, Fixtures.testRegistry());
		GridIndex b = GridIndex.build(doc.withFeatures(reversed), Fixtures.testRegistry());
		Box all = new Box(-9000, -9000, 9000, 9000);
		assertEquals(a.query(all), b.query(all));
		assertEquals(a.all(), b.all());
	}

	@Test
	void hugeFeaturesAreStillFoundByAnyQuery() {
		Feature huge = Feature.create("huge", Fixtures.RIVER, new Geometry.Polyline(List.of(
				new Geometry.Vertex(-500_000, -500_000), new Geometry.Vertex(500_000, 500_000))));
		GridIndex idx = GridIndex.build(PlanDocument.empty(1_000_000, 1).withFeatures(List.of(huge)), Fixtures.testRegistry());
		assertEquals(List.of("huge"), ids(idx.query(new Box(0, 0, 10, 10))));
		assertEquals(List.of("huge"), ids(idx.query(new Box(-1_000_000, -1_000_000, 1_000_000, 1_000_000))));
	}

	@Test
	void byTypeListsAllOfAType() {
		GridIndex idx = GridIndex.build(Fixtures.sampleDocument(), Fixtures.testRegistry());
		assertEquals(List.of("village-1", "village-2"), ids(idx.byType(Fixtures.VILLAGE)));
	}

	@Test
	void duplicateIdsAreRejected() {
		Feature a = Fixtures.villageAt("same", 0, 0, 5);
		assertThrows(IllegalArgumentException.class,
				() -> GridIndex.build(PlanDocument.empty(1000, 1).withFeatures(List.of(a, a)), Fixtures.testRegistry()));
	}
}
