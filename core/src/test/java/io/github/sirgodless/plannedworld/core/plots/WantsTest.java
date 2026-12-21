package io.github.sirgodless.plannedworld.core.plots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.Generation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Wishes of a feature (design doc, section 40.1): they decide how many plots a parent gets and what stands in them. */
class WantsTest {

	private static final Id HAMLET = Id.parse("test:hamlet");
	private static final Id SLOT = Id.parse("test:slot");
	private static final Id MARKET = Id.parse("test:market");
	private static final Id SMITH = Id.parse("test:smith");
	private static final Id HUT = Id.parse("test:hut");
	private static final Id NEVER = Id.parse("test:never");

	private static final Condition NEVER_CONDITION = new Condition() {
		@Override
		public Id id() {
			return NEVER;
		}

		@Override
		public ConditionResult evaluate(ConditionContext context, ConditionSpec spec) {
			return ConditionResult.fail(io.github.sirgodless.plannedworld.api.LocalizedText.of("test.never"));
		}
	};

	private static final String PLAN = """
			world size=8192 seed=3
			random on
			feature h test:hamlet
			  at 0 0
			""";

	/** A hamlet whose wishes and extra types the test chooses; plots are circles of 400 to 500 blocks squared, any number. */
	private static ExtensionRegistry registry(Consumer<FeatureType.Builder> hamlet, FeatureType... more) {
		FeatureType.Builder h = FeatureType.builder(HAMLET, FeatureType.GeometryKind.POINT).influenceRadius(150).tags("settlement")
				.tier(Tiers.SETTLEMENT);
		hamlet.accept(h);
		FeatureType slot = FeatureType.builder(SLOT, FeatureType.GeometryKind.POLYGON).binding(FeatureType.Binding.BOUND)
				.attachesTo("tag:settlement").tier(Tiers.SETTLEMENT)
				.plotRules(PlotRules.builder(PlotRules.Kind.CIRCLE, 400, 500).gap(5).build()).build();
		FeatureType market = FeatureType.builder(MARKET, FeatureType.GeometryKind.POINT).tier(Tiers.SETTLEMENT).tags("trade").priority(40)
				.fitsPlot(SLOT).consumesPlot(true).build();
		FeatureType smith = FeatureType.builder(SMITH, FeatureType.GeometryKind.POINT).tier(Tiers.SETTLEMENT).priority(30)
				.fitsPlot(SLOT).consumesPlot(true).need(NeedSpec.anyOf("test:market", "tag:trade")).build();
		return ExtensionRegistry.of(List.of(Fixtures.extension("test:world", r -> {
			r.featureType(h.build());
			r.featureType(slot);
			r.featureType(market);
			r.featureType(smith);
			for (FeatureType t : more) {
				r.featureType(t);
			}
			r.condition(NEVER_CONDITION);
		})));
	}

	private static Generation.Result run(ExtensionRegistry reg, String plan) {
		return Generation.run(DocumentText.parse(plan, 1, reg), reg, BakeOptions.defaults(1));
	}

	private static List<Feature> below(Feature f, Id type) {
		List<Feature> out = new ArrayList<>();
		for (Feature c : f.children()) {
			if (c.type().equals(type)) {
				out.add(c);
			}
			out.addAll(below(c, type));
		}
		return out;
	}

	private static Feature hamlet(PlanDocument doc) {
		return doc.features().get(0);
	}

	@Test
	void theWishesDecideHowManyPlotsAreMadeAndWhatStandsInThem() {
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:market", 1, 1)).want(WantSpec.of("test:smith", 1, 1)));
		Feature h = hamlet(run(reg, PLAN).document());
		assertEquals(2, below(h, SLOT).size(), "one plot for the market and one for the smith, no more");
		assertEquals(1, below(h, MARKET).size());
		assertEquals(1, below(h, SMITH).size());
	}

	@Test
	void aWishWithNoChanceOrNoNumberMakesNothing() {
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:market", 1, 1).withChance(0)).want(WantSpec.of("test:smith", 0, 0)));
		Feature h = hamlet(run(reg, PLAN).document());
		assertTrue(below(h, SLOT).isEmpty());
		// A required wish ignores the chance
		ExtensionRegistry required = registry(h2 -> h2.want(WantSpec.of("test:market", 1, 1).withChance(0).asRequired()));
		assertEquals(1, below(hamlet(run(required, PLAN).document()), MARKET).size());
	}

	@Test
	void theWishesOfTheFeatureReplaceThoseOfItsTypePerTarget() {
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:market", 1, 1)).want(WantSpec.of("test:smith", 1, 1)));
		PlanDocument input = DocumentText.parse(PLAN, 1, reg);
		PlanDocument mine = input.withFeatures(List.of(hamlet(input).withWants(List.of(WantSpec.of("test:smith", 0, 0)))));
		Feature h = hamlet(Generation.run(mine, reg, BakeOptions.defaults(1)).document());
		assertEquals(1, below(h, MARKET).size(), "the market wish of the type stays");
		assertEquals(0, below(h, SMITH).size(), "the smith wish was replaced by none");
	}

	@Test
	void whatIsThereAlreadyCountsForTheWish() {
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:market", 1, 1)));
		String hand = PLAN + """
				feature h/mine test:slot in=h
				  circle 0 0 r=11
				feature h/mine/market test:market in=h/mine
				  at 0 0
				""";
		Feature h = hamlet(run(reg, hand).document());
		assertEquals(1, below(h, MARKET).size());
		assertEquals(1, below(h, SLOT).size(), "no plot is made for a wish that is met");
	}

	@Test
	void aWaitingEmptyPlotIsUsedBeforeANewOneIsMade() {
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:market", 1, 1)));
		String hand = PLAN + """
				feature h/mine test:slot in=h
				  circle 40 0 r=11
				""";
		Feature h = hamlet(run(reg, hand).document());
		assertEquals(1, below(h, SLOT).size());
		assertEquals(1, below(h, MARKET).size());
	}

	@Test
	void aWishThatCannotBeMetIsAWarningAndTheParentStays() {
		FeatureType picky = FeatureType.builder(Id.parse("test:picky"), FeatureType.GeometryKind.POINT).tier(Tiers.SETTLEMENT)
				.fitsPlot(SLOT).condition(ConditionSpec.of(NEVER)).build();
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:picky", 2, 2)), picky);
		Generation.Result r = run(reg, PLAN);
		assertEquals(0, below(hamlet(r.document()), Id.parse("test:picky")).size());
		assertTrue(r.messages().stream().anyMatch(m -> m.severity() == Message.Severity.WARNING && m.text().key().equals("wants.unmet")),
				r.messages().toString());
		assertEquals(HAMLET, hamlet(r.document()).type());
	}

	@Test
	void aCandidateWhoseNeedCannotBeMetGivesWayToTheNextOne() {
		FeatureType hut = FeatureType.builder(HUT, FeatureType.GeometryKind.POINT).tier(Tiers.SETTLEMENT).fitsPlot(SLOT).consumesPlot(true).build();
		// A smith is wanted, but there is no market and no wish for one: the plot is filled with the hut instead
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:smith", 1, 1)), hut);
		Generation.Result r = run(reg, PLAN);
		Feature h = hamlet(r.document());
		assertEquals(0, below(h, SMITH).size());
		assertEquals(1, below(h, HUT).size(), "the hut took the plot");
		assertTrue(r.messages().stream().anyMatch(m -> m.text().key().equals("wants.unmet")));
	}

	@Test
	void theResultIsTheSameWhenRunAgain() {
		ExtensionRegistry reg = registry(h -> h.want(WantSpec.of("test:market", 0, 1).withChance(0.5)).want(WantSpec.of("test:smith", 1, 1)));
		PlanDocument first = run(reg, PLAN).document();
		assertEquals(first, Generation.run(first, reg, BakeOptions.defaults(2)).document());
	}
}
