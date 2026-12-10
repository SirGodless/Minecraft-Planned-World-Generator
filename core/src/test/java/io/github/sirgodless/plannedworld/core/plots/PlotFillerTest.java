package io.github.sirgodless.plannedworld.core.plots;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.Generation;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Features are put into plots: one consuming feature per plot, non-consuming ones next to it, hand-placed ones stay. */
class PlotFillerTest {

	private static final Id LAND = Id.parse("test:land");
	private static final Id PLOT = Id.parse("test:coast_plot");
	private static final Id CLIFF = Id.parse("test:cliff");
	private static final Id BEACH = Id.parse("test:beach");

	private static final String PLAN = """
			world size=8192 seed=3
			random on
			feature land1 test:land
			  area
			  v -2000 -2000
			  v 2000 -2000
			  v 2000 2000
			  v -2000 2000
			""";

	private static ExtensionRegistry registry(double fill, boolean beachConsumes, Consumer<FeatureType.Builder> cliff) {
		FeatureType land = FeatureType.builder(LAND, FeatureType.GeometryKind.POLYGON).tier(Tiers.LANDFORM).build();
		FeatureType plot = FeatureType.builder(PLOT, FeatureType.GeometryKind.POLYGON).binding(FeatureType.Binding.BOUND)
				.attachesTo("test:land").tier(Tiers.DETAIL)
				.plotRules(PlotRules.builder(PlotRules.Kind.CIRCLE, 20000, 60000).count(0, 4).fill(fill).build()).build();
		FeatureType.Builder cliffBuilder = FeatureType.builder(CLIFF, FeatureType.GeometryKind.POINT).tier(Tiers.SETTLEMENT)
				.fitsPlot(PLOT).consumesPlot(true).priority(1);
		cliff.accept(cliffBuilder);
		FeatureType beach = FeatureType.builder(BEACH, FeatureType.GeometryKind.POLYGON).tier(Tiers.SETTLEMENT).fitsPlot(PLOT).consumesPlot(beachConsumes).priority(2).build();
		return ExtensionRegistry.of(List.of(Fixtures.extension("test:world", r -> {
			r.featureType(land);
			r.featureType(plot);
			r.featureType(cliffBuilder.build());
			r.featureType(beach);
		})));
	}

	private static List<Feature> plots(PlanDocument doc) {
		return doc.features().get(0).children();
	}

	private static PlanDocument run(ExtensionRegistry reg, String text) {
		return Generation.run(DocumentText.parse(text, 1, reg), reg, BakeOptions.defaults(1)).document();
	}

	@Test
	void aConsumingFeatureFillsEveryPlotAndAPointTakesItsMiddle() {
		ExtensionRegistry reg = registry(1, true, b -> {
		});
		PlanDocument doc = run(reg, PLAN);
		List<Feature> plots = plots(doc);
		assertEquals(4, plots.size());
		for (Feature plot : plots) {
			assertEquals(1, plot.children().size(), plot.id() + " takes exactly one feature: " + plot.children());
			Feature child = plot.children().get(0);
			assertEquals(plot.id() + "/" + child.type().name(), child.id());
			assertEquals("plannedworld:plots_tier2_fill", child.origin().generator());
			if (child.type().equals(CLIFF)) {
				Geometry.Polygon p = (Geometry.Polygon) plot.geometry();
				Geometry.PointGeom at = (Geometry.PointGeom) child.geometry();
				assertEquals(p.shape().anchorX(), at.x() + p.anchorX(), 1e-6);
				assertEquals(p.shape().anchorZ(), at.z() + p.anchorZ(), 1e-6);
			}
		}
	}

	@Test
	void aFeatureThatDoesNotConsumeLeavesTheOtherCandidateRoomAndTheTypeThatDoesNotFitStaysOut() {
		// Neither consumes the plot, so both stand in it (in the order of the draw)
		ExtensionRegistry reg = registry(1, false, b -> b.consumesPlot(false));
		for (Feature plot : plots(run(reg, PLAN))) {
			assertEquals(List.of(BEACH, CLIFF), plot.children().stream().map(Feature::type).sorted().toList());
		}
	}

	@Test
	void aPlotWithAHandPlacedChildIsNotFilled() {
		ExtensionRegistry reg = registry(1, true, b -> {
		});
		String hand = PLAN + """
				feature land1/mine test:coast_plot in=land1
				  circle 1000 0 r=100
				feature land1/mine/mark test:beach in=land1/mine
				  area
				  v 900 -100
				  v 1100 -100
				  v 1100 100
				""";
		List<Feature> plots = plots(run(reg, hand));
		Feature mine = plots.stream().filter(f -> f.id().equals("land1/mine")).findFirst().orElseThrow();
		assertEquals(List.of("land1/mine/mark"), mine.children().stream().map(Feature::id).toList());
		assertEquals(4, plots.size());
	}

	@Test
	void runningAgainGivesTheSameDocument() {
		ExtensionRegistry reg = registry(1, true, b -> {
		});
		PlanDocument first = run(reg, PLAN);
		PlanDocument again = Generation.run(first, reg, BakeOptions.defaults(2)).document();
		assertEquals(first, again);
	}
}
