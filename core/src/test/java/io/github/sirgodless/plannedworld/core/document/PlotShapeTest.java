package io.github.sirgodless.plannedworld.core.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlotShapeTest {

	private static final String TEXT = """
			world size=4096 seed=1
			feature a1 test:river
			  param depth=3
			  line
			  v 0 0
			  v 100 0
			feature p1 test:coast_plot in=a1
			  circle 100 200 r=60
			feature p2 test:coast_plot in=a1
			  rect -300 50 w=120 d=80 rot=30
			feature p3 test:coast_plot in=a1
			  path
			  v 10 10
			  v 50 10
			  v 50 40
			feature p4 test:coast_plot in=a1 generated=plots
			  blob -2400 -1200 speed=1.5 seed=123 size=40000
			""";

	private static Geometry.Polygon polygon(PlanDocument doc, String id) {
		return (Geometry.Polygon) find(doc.features().get(0).children(), id).geometry();
	}

	private static Feature find(List<Feature> list, String id) {
		return list.stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
	}

	@Test
	void textGivesShapesAndPolygonsAndExportsTheSameText() {
		PlanDocument doc = DocumentText.parse(TEXT, 1, null);
		assertEquals(new PlotShape.Circle(100, 200, 60), polygon(doc, "p1").shape());
		assertEquals(new PlotShape.Rect(-300, 50, 120, 80, 30), polygon(doc, "p2").shape());
		assertInstanceOf(PlotShape.Path.class, polygon(doc, "p3").shape());
		assertEquals(new PlotShape.Blob(-2400, -1200, 1.5, 123, 40000), polygon(doc, "p4").shape());
		for (String id : List.of("p1", "p2", "p3", "p4")) {
			assertTrue(polygon(doc, id).ring().size() >= 3, id);
		}
		String exported = DocumentText.export(doc);
		assertEquals(doc, DocumentText.parse(exported, 1, null));
		assertEquals(exported, DocumentText.export(DocumentText.parse(exported, 1, null)));
	}

	@Test
	void binaryFormatKeepsTheDefinition() {
		PlanDocument doc = DocumentText.parse(TEXT, 1, null);
		PlanDocument back = DocumentCodec.decode(DocumentCodec.encode(doc));
		assertEquals(doc, back);
		assertEquals(new PlotShape.Blob(-2400, -1200, 1.5, 123, 40000), polygon(back, "p4").shape());
	}

	@Test
	void rectangleOutlineIsRotatedAroundItsCenter() {
		List<Geometry.PointGeom> ring = new PlotShape.Rect(10, 20, 8, 4, 90).outline();
		// Turned by 90 degrees: the long side lies along z
		double minX = ring.stream().mapToDouble(Geometry.PointGeom::x).min().orElseThrow();
		double maxX = ring.stream().mapToDouble(Geometry.PointGeom::x).max().orElseThrow();
		double minZ = ring.stream().mapToDouble(Geometry.PointGeom::z).min().orElseThrow();
		double maxZ = ring.stream().mapToDouble(Geometry.PointGeom::z).max().orElseThrow();
		assertEquals(4, maxX - minX, 1e-9);
		assertEquals(8, maxZ - minZ, 1e-9);
		assertEquals(10, (minX + maxX) / 2, 1e-9);
		assertEquals(20, (minZ + maxZ) / 2, 1e-9);
	}

	@Test
	void circleOutlineLiesOnTheCircleAndGrowsWithTheRadius() {
		PlotShape.Circle c = new PlotShape.Circle(5, -5, 100);
		for (Geometry.PointGeom p : c.outline()) {
			assertEquals(100, Math.hypot(p.x() - 5, p.z() + 5), 1e-9);
		}
		assertTrue(c.outline().size() > new PlotShape.Circle(5, -5, 10).outline().size());
		assertEquals(c.outline(), new PlotShape.Circle(5, -5, 100).outline());
	}

	@Test
	void onlyTheBlobGrows() {
		assertTrue(new PlotShape.Blob(0, 0, 1, 0, 100).grows());
		assertFalse(new PlotShape.Circle(0, 0, 1).grows());
		assertEquals(8, new PlotShape.Blob(0, 0, 1, 0, 100).outline().size());
	}

	@Test
	void translatingMovesTheDefinitionAndTheOutline() {
		Geometry.Polygon p = Geometry.Polygon.of(new PlotShape.Circle(0, 0, 10));
		Geometry.Polygon moved = (Geometry.Polygon) p.translated(100, -50);
		assertEquals(new PlotShape.Circle(100, -50, 10), moved.shape());
		assertEquals(moved.ring(), moved.shape().outline());
	}

	@Test
	void invalidValuesAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> new PlotShape.Circle(0, 0, 0));
		assertThrows(IllegalArgumentException.class, () -> new PlotShape.Rect(0, 0, 5, -1, 0));
		assertThrows(IllegalArgumentException.class, () -> new PlotShape.Blob(0, 0, 0, 1, 10));
		assertThrows(IllegalArgumentException.class, () -> new PlotShape.Blob(0, 0, 1, 1, Double.NaN));
		assertThrows(IllegalArgumentException.class, () -> new PlotShape.Path(List.of(new Geometry.PointGeom(0, 0), new Geometry.PointGeom(1, 1))));
	}

	@Test
	void textErrorsNameTheLine() {
		assertThrows(DocumentTextException.class, () -> DocumentText.parse("feature p test:coast_plot\n  circle 1 2\n", 1, null));
		assertThrows(DocumentTextException.class, () -> DocumentText.parse("feature p test:coast_plot\n  circle 1 2 r=5 w=3\n", 1, null));
		assertThrows(DocumentTextException.class, () -> DocumentText.parse("feature p test:coast_plot\n  blob 1 2 speed=1\n", 1, null));
		assertThrows(DocumentTextException.class, () -> DocumentText.parse("feature p test:coast_plot\n  circle 1 2 r=5\n  v 1 1\n", 1, null));
		assertThrows(DocumentTextException.class, () -> DocumentText.parse("feature p test:coast_plot\n  circle 1 2 r=5\n  at 1 1\n", 1, null));
	}

	@Test
	void areasKeepWorldCoordinatesBelowAParent() {
		PlanDocument doc = DocumentText.parse(TEXT, 1, null);
		GridIndex index = GridIndex.build(doc, Fixtures.testRegistry());
		// The parent a1 is a line starting at (0, 0); the circle p1 lies where the text puts it
		io.github.sirgodless.plannedworld.api.model.Box b = index.byId("p1").orElseThrow().bounds();
		assertEquals(40, b.minX(), 1e-6);
		assertEquals(160, b.maxX(), 1e-6);
		assertEquals(140, b.minZ(), 0.5);
		assertEquals(260, b.maxZ(), 0.5);
		// A parent that does not start at the origin shifts points and lines, not areas
		PlanDocument shifted = DocumentText.parse(TEXT.replace("v 0 0\n  v 100 0", "v 1000 1000\n  v 1100 1000"), 1, null);
		assertEquals(40, GridIndex.build(shifted, Fixtures.testRegistry()).byId("p1").orElseThrow().bounds().minX(), 1e-6);
	}
}
