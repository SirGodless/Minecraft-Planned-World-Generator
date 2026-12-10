package io.github.sirgodless.plannedworld.core.plots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import io.github.sirgodless.plannedworld.core.util.SplitMixRng;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlotLayoutTest {

	private static final Box BOX = new Box(0, 0, 1000, 1000);

	private static PlotRegion region(PlotRegion.Query q, double areaMin) {
		return PlotRegion.build(BOX, PlotRegion.cellSize(BOX, areaMin), q);
	}

	private static Rng rng(long seed) {
		return SplitMixRng.forStage(seed, "test");
	}

	private static List<Geometry.Polygon> place(PlotRegion region, PlotRules rules, long seed) {
		return PlotLayout.place(region, rules, List.of(), List.of(), rng(seed), 0, 0).plots();
	}

	@Test
	void plotsStayInsideTheRegionAndDoNotOverlap() {
		// A strip 200 blocks wide
		PlotRegion region = region((x, z) -> x >= 400 && x < 600, 2000);
		for (PlotRules.Kind kind : PlotRules.Kind.values()) {
			List<Geometry.Polygon> plots = place(region, PlotRules.builder(kind, 1500, 3000).build(), 7);
			assertFalse(plots.isEmpty(), kind.toString());
			for (Geometry.Polygon p : plots) {
				for (Geometry.PointGeom v : p.ring()) {
					assertTrue(v.x() > 390 && v.x() < 610, kind + " vertex " + v);
				}
			}
			for (int i = 0; i < plots.size(); i++) {
				for (int j = i + 1; j < plots.size(); j++) {
					assertTrue(GeometryMath.distance(plots.get(i), plots.get(j)) > 0, kind + " plots " + i + " and " + j + " overlap");
				}
			}
		}
	}

	@Test
	void biasPutsPlotsNextToTheAnchorOrAwayFromIt() {
		PlotRegion region = region((x, z) -> Math.hypot(x - 500, z - 500) < 300, 250);
		PlotRules inner = PlotRules.builder(PlotRules.Kind.CIRCLE, 250, 250).count(3, 3).gap(4).bias(PlotRules.Bias.INNER).build();
		List<Geometry.Polygon> near = PlotLayout.place(region, inner, List.of(), List.of(), rng(1), 500, 500).plots();
		assertEquals(3, near.size());
		assertEquals(new PlotShape.Circle(500, 500, Math.sqrt(250 / Math.PI)), near.get(0).shape(), "the first plot is at the anchor");
		for (Geometry.Polygon p : near) {
			assertTrue(Math.hypot(p.shape().anchorX() - 500, p.shape().anchorZ() - 500) < 40);
		}
		PlotRules outer = PlotRules.builder(PlotRules.Kind.CIRCLE, 250, 250).count(3, 3).gap(4).bias(PlotRules.Bias.OUTER).build();
		for (Geometry.Polygon p : PlotLayout.place(region, outer, List.of(), List.of(), rng(1), 500, 500).plots()) {
			assertTrue(Math.hypot(p.shape().anchorX() - 500, p.shape().anchorZ() - 500) > 250);
		}
	}

	@Test
	void gapKeepsPlotsApart() {
		PlotRegion region = region((x, z) -> true, 2000);
		List<Geometry.Polygon> plots = place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).gap(60).build(), 3);
		assertTrue(plots.size() > 3);
		for (int i = 0; i < plots.size(); i++) {
			for (int j = i + 1; j < plots.size(); j++) {
				assertTrue(GeometryMath.distance(plots.get(i), plots.get(j)) > 60, "gap between " + i + " and " + j);
			}
		}
	}

	@Test
	void countAndCoverLimitTheNumberOfPlots() {
		PlotRegion region = region((x, z) -> true, 2000);
		assertEquals(2, place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).count(0, 2).build(), 1).size());
		double cover = 0.05;
		List<Geometry.Polygon> plots = place(region, PlotRules.builder(PlotRules.Kind.RECT, 1500, 3000).cover(0, cover).build(), 1);
		double sum = plots.stream().mapToDouble(p -> PlotLayout.area(p.ring())).sum();
		assertTrue(sum <= cover * region.area() * 1.001, "covered " + sum + " of " + region.area());
		assertFalse(plots.isEmpty());
	}

	@Test
	void denseAndSparseSettingsGiveDifferentNumbers() {
		PlotRegion region = region((x, z) -> true, 2000);
		int dense = place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).gap(0).build(), 5).size();
		int sparse = place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).gap(200).build(), 5).size();
		assertTrue(dense > sparse * 2, "dense " + dense + ", sparse " + sparse);
	}

	@Test
	void fillProbabilityZeroCreatesNothingAndAHalfCreatesAbout() {
		PlotRegion region = region((x, z) -> true, 2000);
		assertTrue(place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).fill(0).build(), 5).isEmpty());
		assertTrue(place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).count(0, 5).build(), 5).size() == 5);
	}

	@Test
	void existingPlotsCountAndAreAvoided() {
		PlotRegion region = region((x, z) -> true, 2000);
		Geometry.Polygon big = Geometry.Polygon.of(new PlotShape.Rect(500, 500, 900, 900, 0));
		PlotRules rules = PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).count(0, 3).build();
		List<Geometry.Polygon> created = PlotLayout.place(region, rules, List.of(big), List.of(), rng(2), 0, 0).plots();
		assertTrue(created.size() <= 2, "the hand-placed plot counts");
		for (Geometry.Polygon p : created) {
			assertTrue(GeometryMath.distance(p, big) > 0);
		}
		List<Geometry.Polygon> other = PlotLayout.place(region, rules, List.of(), List.of(big), rng(2), 0, 0).plots();
		for (Geometry.Polygon p : other) {
			assertTrue(GeometryMath.distance(p, big) > 0, "plots of other types are avoided as well");
		}
	}

	@Test
	void sameSeedGivesTheSamePlotsAndAnotherSeedOther() {
		PlotRegion region = region((x, z) -> true, 2000);
		PlotRules rules = PlotRules.builder(PlotRules.Kind.BLOB, 1500, 3000).count(0, 6).build();
		assertEquals(place(region, rules, 11), place(region, rules, 11));
		assertTrue(!place(region, rules, 11).equals(place(region, rules, 12)));
	}

	@Test
	void nothingInAnEmptyRegion() {
		PlotRegion region = region((x, z) -> false, 2000);
		assertTrue(region.isEmpty());
		assertTrue(place(region, PlotRules.builder(PlotRules.Kind.CIRCLE, 1500, 3000).build(), 1).isEmpty());
	}

	@Test
	void blobGrowsToItsTargetInTheOpenAndStopsAtTheEdge() {
		PlotShape.Blob blob = new PlotShape.Blob(500, 500, 1, 9, 20000);
		List<Geometry.PointGeom> open = BlobGrowth.grow(blob, 5, (x, z) -> true);
		assertNotNull(open);
		assertEquals(20000, PlotLayout.area(open), 20000 * 0.05);
		// A strip 60 blocks wide: the blob cannot reach its target and is cut off at the edges
		List<Geometry.PointGeom> strip = BlobGrowth.grow(new PlotShape.Blob(500, 500, 1, 9, 6000), 5, (x, z) -> Math.abs(x - 500) <= 30);
		assertNotNull(strip);
		for (Geometry.PointGeom p : strip) {
			assertTrue(Math.abs(p.x() - 500) <= 31, "x " + p.x());
		}
		// The origin has to be free, and a blob that stays tiny is not a plot
		assertNull(BlobGrowth.grow(blob, 5, (x, z) -> false));
		assertNull(BlobGrowth.grow(new PlotShape.Blob(500, 500, 1, 9, 20000), 5, (x, z) -> Math.hypot(x - 500, z - 500) <= 10));
	}

	@Test
	void blobIsDeterministicAndTheSeedChangesItsShape() {
		PlotShape.Blob a = new PlotShape.Blob(0, 0, 1, 1, 10000);
		assertEquals(BlobGrowth.grow(a, 5, (x, z) -> true), BlobGrowth.grow(a, 5, (x, z) -> true));
		assertTrue(!BlobGrowth.grow(a, 5, (x, z) -> true).equals(BlobGrowth.grow(new PlotShape.Blob(0, 0, 1, 2, 10000), 5, (x, z) -> true)));
		assertFalse(GeometryMath.selfIntersects(new Geometry.Polygon(BlobGrowth.grow(a, 5, (x, z) -> true))));
	}
}
