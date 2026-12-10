package io.github.sirgodless.plannedworld.core.plots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.Generation;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The plot generator of the core: plots of a type appear where the queries of the type hold. */
class PlotGeneratorTest {

	private static final Id LAND = Id.parse("test:land");
	private static final Id COAST = Id.parse("test:coast_plot");
	private static final Id EAST = Id.parse("test:east");

	/** Holds where x is greater than the parameter {@code from} (default 0). */
	private static final Condition EAST_CONDITION = new Condition() {
		@Override
		public Id id() {
			return EAST;
		}

		@Override
		public List<FeatureType.ParamSpec> params() {
			return List.of(FeatureType.ParamSpec.number("from", -100000, 100000, 0));
		}

		@Override
		public ConditionResult evaluate(ConditionContext context, ConditionSpec spec) {
			return context.x() > number(spec, "from") ? ConditionResult.pass(1) : ConditionResult.fail(
					io.github.sirgodless.plannedworld.api.LocalizedText.of("test.not_east"));
		}
	};

	private static ExtensionRegistry registry(PlotRules rules) {
		FeatureType land = FeatureType.builder(LAND, FeatureType.GeometryKind.POLYGON).tier(Tiers.LANDFORM).build();
		FeatureType coast = FeatureType.builder(COAST, FeatureType.GeometryKind.POLYGON).binding(FeatureType.Binding.BOUND)
				.attachesTo("test:land").tier(Tiers.DETAIL).condition(ConditionSpec.of(EAST))
				.plotRules(rules).build();
		return ExtensionRegistry.of(List.of(Fixtures.extension("test:world", r -> {
			r.featureType(land);
			r.featureType(coast);
			r.condition(EAST_CONDITION);
		})));
	}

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

	private static List<Feature> plots(PlanDocument doc) {
		return doc.features().get(0).children();
	}

	@Test
	void plotsAppearBelowTheParentOnlyWhereTheQueryHolds() {
		ExtensionRegistry reg = registry(PlotRules.builder(PlotRules.Kind.BLOB, 20000, 60000).count(0, 5).build());
		Generation.Result result = Generation.run(DocumentText.parse(PLAN, 1, reg), reg, BakeOptions.defaults(1));
		List<Feature> plots = plots(result.document());
		assertEquals(5, plots.size());
		for (Feature p : plots) {
			assertEquals(COAST, p.type());
			assertTrue(p.id().startsWith("land1/coast_plot_"), p.id());
			assertEquals(Feature.OriginKind.GENERATED, p.origin().kind());
			assertEquals("plannedworld:plots_tier2", p.origin().generator());
			Geometry.Polygon poly = (Geometry.Polygon) p.geometry();
			assertTrue(poly.shape() instanceof PlotShape.Blob);
			for (Geometry.PointGeom v : poly.ring()) {
				assertTrue(v.x() > -50, "vertex in the west: " + v);
			}
		}
	}

	@Test
	void runningAgainOnTheResultGivesTheSameDocument() {
		ExtensionRegistry reg = registry(PlotRules.builder(PlotRules.Kind.CIRCLE, 20000, 60000).count(0, 4).build());
		PlanDocument first = Generation.run(DocumentText.parse(PLAN, 1, reg), reg, BakeOptions.defaults(1)).document();
		PlanDocument again = Generation.run(first, reg, BakeOptions.defaults(2)).document();
		assertEquals(first, again);
		assertEquals(4, plots(again).size());
	}

	@Test
	void aHandPlacedPlotStaysAndCountsForTheLimit() {
		ExtensionRegistry reg = registry(PlotRules.builder(PlotRules.Kind.CIRCLE, 20000, 60000).count(0, 3).build());
		String withHand = PLAN + """
				feature land1/mine test:coast_plot in=land1
				  circle 1000 0 r=100
				""";
		PlanDocument doc = Generation.run(DocumentText.parse(withHand, 1, reg), reg, BakeOptions.defaults(1)).document();
		List<Feature> plots = plots(doc);
		assertEquals(3, plots.size(), "one by hand and two generated");
		Feature mine = plots.stream().filter(f -> f.id().equals("land1/mine")).findFirst().orElseThrow();
		assertEquals(Feature.OriginKind.MANUAL, mine.origin().kind());
		assertEquals(new PlotShape.Circle(1000, 0, 100), ((Geometry.Polygon) mine.geometry()).shape());
	}

	@Test
	void blockedPlotTypeIsNotGenerated() {
		ExtensionRegistry reg = registry(PlotRules.builder(PlotRules.Kind.CIRCLE, 20000, 60000).build());
		PlanDocument doc = DocumentText.parse(PLAN + "block test:coast_plot\n", 1, reg);
		assertTrue(plots(Generation.run(doc, reg, BakeOptions.defaults(1)).document()).isEmpty());
	}

	@Test
	void tooFewPlotsAreReportedAsAWarning() {
		ExtensionRegistry reg = registry(PlotRules.builder(PlotRules.Kind.CIRCLE, 20000, 60000).count(2, 5).build());
		// A parent where the query never holds: the whole polygon lies in the west
		String west = PLAN.replace("v 2000 -2000", "v -100 -2000").replace("v 2000 2000", "v -100 2000");
		Generation.Result result = Generation.run(DocumentText.parse(west, 1, reg), reg, BakeOptions.defaults(1));
		assertTrue(plots(result.document()).isEmpty());
		assertTrue(result.messages().stream().anyMatch(m -> m.severity() == Message.Severity.WARNING && m.text().key().equals("plots.too_few")),
				result.messages().toString());
	}

	@Test
	void withoutRandomModeNothingIsGenerated() {
		ExtensionRegistry reg = registry(PlotRules.builder(PlotRules.Kind.CIRCLE, 20000, 60000).build());
		PlanDocument off = DocumentText.parse(PLAN, 1, reg).withRandom(false);
		assertFalse(plots(Generation.run(off, reg, BakeOptions.defaults(1)).document()).size() > 0);
	}
}
