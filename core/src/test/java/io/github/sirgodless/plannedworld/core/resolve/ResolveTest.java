package io.github.sirgodless.plannedworld.core.resolve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.FeatureType.GeometryKind;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.api.stage.StandardStages;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.document.DocumentValidator;
import io.github.sirgodless.plannedworld.core.document.PlanValidationException;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.registry.RegistryException;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Tests of the mechanism of milestone 4 without the base extension: conditions, combinations, dependencies
 * ({@code needs}), messages and order (design doc, sections 6 to 9). The smith example: a village, a smith that needs
 * a market.
 */
class ResolveTest {

	static final Id HAMLET = Id.parse("test:hamlet");
	static final Id MARKET = Id.parse("test:market");
	static final Id SMITH = Id.parse("test:blacksmith");
	static final Id NEVER = Id.parse("test:never");
	static final Id EAST_OF = Id.parse("test:east_of");
	static final Id ALL = Id.parse("plannedworld:all");
	static final Id ANY = Id.parse("plannedworld:any");
	static final Id NOT = Id.parse("plannedworld:not");

	static final class Never implements Condition {
		@Override
		public Id id() {
			return NEVER;
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			return ConditionResult.fail(LocalizedText.of("test.never", ctx.subject().feature().id()));
		}
	}

	static final class EastOf implements Condition {
		@Override
		public Id id() {
			return EAST_OF;
		}

		@Override
		public List<FeatureType.ParamSpec> params() {
			return List.of(FeatureType.ParamSpec.number("x", -10000, 10000, 0));
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			return ctx.x() >= number(spec, "x") ? ConditionResult.pass(0.5) : ConditionResult.fail(LocalizedText.of("test.east_of", Double.toString(ctx.x())));
		}
	}

	static final Id SLOT = Id.parse("test:slot");

	static FeatureType hamlet() {
		return FeatureType.builder(HAMLET, GeometryKind.POINT).influenceRadius(200).tags("settlement").priority(50).build();
	}

	/** A plot of a hamlet; the parts of the hamlet stand in plots. */
	static FeatureType slot() {
		return FeatureType.builder(SLOT, GeometryKind.POLYGON).binding(FeatureType.Binding.BOUND).attachesTo("tag:settlement")
				.plotRules(PlotRules.builder(PlotRules.Kind.CIRCLE, 50, 100).build()).build();
	}

	static FeatureType market() {
		return FeatureType.builder(MARKET, GeometryKind.POINT).priority(40).fitsPlot(SLOT).build();
	}

	static FeatureType smith() {
		return FeatureType.builder(SMITH, GeometryKind.POINT).priority(30).fitsPlot(SLOT).need(NeedSpec.require(MARKET)).build();
	}

	/** A hamlet at the origin with two plots, {@code v/s1} in the middle and {@code v/s2} 60 blocks east. */
	static final String HAMLET_PLAN = """
			feature v test:hamlet
			  at 0 0
			feature v/s1 test:slot in=v
			  circle 0 0 r=5
			feature v/s2 test:slot in=v
			  circle 60 0 r=5
			""";

	static Extension extension(FeatureType... more) {
		return Fixtures.extension("test:village", r -> {
			r.featureType(hamlet());
			r.featureType(slot());
			r.featureType(market());
			r.featureType(smith());
			for (FeatureType t : more) {
				r.featureType(t);
			}
			r.condition(new Never());
			r.condition(new EastOf());
		});
	}

	static ExtensionRegistry registry(FeatureType... more) {
		return ExtensionRegistry.of(List.of(extension(more)));
	}

	static PlanResult run(ExtensionRegistry reg, String plan, int threads) {
		return PlanRunner.run(DocumentText.parse("world size=4096 seed=1\n" + plan, 1, reg), reg, threads);
	}

	static ResolvedFeature feature(PlanResult r, String id) {
		return r.resolved().byId(id).orElseThrow(() -> new AssertionError("Feature missing: " + id));
	}

	static List<String> keys(PlanResult r, Message.Severity severity, String id) {
		List<String> out = new ArrayList<>();
		for (Message m : r.messages()) {
			if (m.severity() == severity && id.equals(m.featureId())) {
				out.add(m.text().key());
			}
		}
		return out;
	}

	// ---- smith example ----

	@Test
	void theSmithFindsTheMarketInTheSameSettlementAcrossPlots() {
		PlanResult r = run(registry(), HAMLET_PLAN + """
				feature v/m test:market in=v/s1
				  at 0 0
				feature v/smithy test:blacksmith in=v/s2
				  at 0 0
				""", 1);
		assertTrue(feature(r, "v/m").active());
		assertTrue(feature(r, "v/smithy").active());
		assertEquals("v/s2", feature(r, "v/smithy").placed().parentId());
		// A child of a plot is placed relative to the middle of the plot
		assertEquals(60, ((Geometry.PointGeom) feature(r, "v/smithy").placed().geometry()).x(), 1e-9);
		assertTrue(r.messages().isEmpty(), r.messages().toString());
	}

	@Test
	void withoutAMarketTheNeedFailsWithAReason() {
		String plan = HAMLET_PLAN + """
				feature v/smithy test:blacksmith in=v/s2 %s
				  at 0 0
				""";
		PlanResult generated = run(registry(), plan.formatted("generated=gen"), 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(generated, "v/smithy").status());
		assertTrue(keys(generated, Message.Severity.NOT_GENERATED, "v/smithy").contains("resolve.not_generated"));
		Message m = generated.messages().stream().filter(x -> "v/smithy".equals(x.featureId())).findFirst().orElseThrow();
		assertTrue(m.text().args().contains("resolve.need_failed") && m.text().args().contains("resolve.need_missing"), m.text().toString());
		assertTrue(generated.resolved().byId("v/market").isEmpty(), "The core does not create the market");

		// Hand-placed: it stays, with a warning
		PlanResult manual = run(registry(), plan.formatted(""), 1);
		assertTrue(feature(manual, "v/smithy").active());
		assertEquals(List.of("resolve.not_met"), keys(manual, Message.Severity.WARNING, "v/smithy"));
	}

	@Test
	void aNeedAcceptsAnyOfItsAlternativesAndTagsCountForTypesThatComeLater() {
		FeatureType mine = FeatureType.builder(Id.parse("test:mine"), GeometryKind.POINT).tags("trade").fitsPlot(SLOT).build();
		FeatureType armorer = FeatureType.builder(Id.parse("test:armorer"), GeometryKind.POINT).fitsPlot(SLOT)
				.need(NeedSpec.anyOf("test:market", "tag:trade")).build();
		ExtensionRegistry reg = registry(mine, armorer);
		String plan = HAMLET_PLAN + """
				feature v/mine test:mine in=v/s1
				  at 0 0
				feature v/armorer test:armorer in=v/s2 generated=gen
				  at 0 0
				""";
		// A mine carries the tag: it serves as the source of trade although it is no market
		assertTrue(feature(run(reg, plan, 1), "v/armorer").active());
		// Without any source the armorer does not exist
		PlanResult none = run(reg, HAMLET_PLAN + """
				feature v/armorer test:armorer in=v/s2 generated=gen
				  at 0 0
				""", 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(none, "v/armorer").status());
		Message m = none.messages().stream().filter(x -> "v/armorer".equals(x.featureId())).findFirst().orElseThrow();
		assertTrue(m.text().args().contains("test:market|tag:trade"), m.text().toString());
	}

	@Test
	void aMarketInAnotherSettlementDoesNotCount() {
		PlanResult r = run(registry(), HAMLET_PLAN + """
				feature w test:hamlet
				  at 1000 0
				feature w/s1 test:slot in=w
				  circle 1000 0 r=5
				feature w/m test:market in=w/s1
				  at 0 0
				feature v/smithy test:blacksmith in=v/s2 generated=gen
				  at 0 0
				""", 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "v/smithy").status());
		assertTrue(feature(r, "w/m").active());
	}

	// ---- conditions ----

	@Test
	void failedConditionsDependOnOriginAndMustHave() {
		String plan = HAMLET_PLAN + """
				feature v/a test:market in=v/s1 %s
				  at 0 0
				  condition test:never
				""";
		// generated: does not exist, and nothing more is created for it
		PlanResult generated = run(registry(), plan.formatted("generated=gen"), 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(generated, "v/a").status());
		assertEquals(List.of("resolve.not_generated"), keys(generated, Message.Severity.NOT_GENERATED, "v/a"));
		// generated and must_have: built, with a warning
		PlanResult must = run(registry(), plan.formatted("generated=gen must_have"), 1);
		assertTrue(feature(must, "v/a").active());
		assertEquals(List.of("resolve.not_met"), keys(must, Message.Severity.WARNING, "v/a"));
		// hand-placed: stays, with a warning
		PlanResult manual = run(registry(), plan.formatted(""), 1);
		assertTrue(feature(manual, "v/a").active());
		assertEquals(List.of("resolve.not_met"), keys(manual, Message.Severity.WARNING, "v/a"));
	}

	@Test
	void childrenOfAFeatureThatIsNotGeneratedAreNotGeneratedEither() {
		PlanResult r = run(registry(), """
				feature v test:hamlet generated=gen
				  at 0 0
				  condition test:never
				feature v/s1 test:slot in=v
				  circle 0 0 r=5
				feature v/m test:market in=v/s1
				  at 0 0
				""", 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "v").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "v/m").status());
		assertEquals(List.of("resolve.parent_not_generated"), keys(r, Message.Severity.NOT_GENERATED, "v/m"));
	}

	@Test
	void combinationsAllAnyNot() {
		String plan = HAMLET_PLAN + """
				feature v/a test:market in=v/s1 generated=gen
				  at 0 0
				  condition %s
				""";
		assertTrue(feature(run(registry(), plan.formatted("plannedworld:all\n    condition test:east_of x=-10\n    condition test:east_of x=-20\n  end"), 1), "v/a").active());
		assertFalse(feature(run(registry(), plan.formatted("plannedworld:all\n    condition test:east_of x=-10\n    condition test:never\n  end"), 1), "v/a").active());
		assertTrue(feature(run(registry(), plan.formatted("plannedworld:any\n    condition test:never\n    condition test:east_of x=-10\n  end"), 1), "v/a").active());
		assertFalse(feature(run(registry(), plan.formatted("plannedworld:any\n    condition test:never\n    condition test:never\n  end"), 1), "v/a").active());
		assertTrue(feature(run(registry(), plan.formatted("plannedworld:not\n    condition test:never\n  end"), 1), "v/a").active());
		assertFalse(feature(run(registry(), plan.formatted("plannedworld:not\n    condition test:east_of x=-10\n  end"), 1), "v/a").active());
	}

	@Test
	void theWeightIsTheProductOfTheConditions() {
		PlanResult r = run(registry(), HAMLET_PLAN + """
				feature v/a test:market in=v/s1
				  at 0 0
				  condition test:east_of x=-100
				  condition test:east_of x=-100
				""", 1);
		assertEquals(0.25, feature(r, "v/a").weight(), 1e-12);
	}

	@Test
	void theConditionsOfATypeApplyUnlessTheFeatureNamesItsOwn() {
		FeatureType picky = FeatureType.builder(Id.parse("test:picky"), GeometryKind.POINT).condition(ConditionSpec.of(NEVER)).build();
		ExtensionRegistry reg = registry(picky);
		String plan = """
				feature p test:picky generated=gen
				  at 0 0
				feature q test:picky generated=gen
				  at 0 0
				  condition test:east_of x=-5
				""";
		PlanResult r = run(reg, plan, 1);
		assertFalse(feature(r, "p").active());
		assertTrue(feature(r, "q").active());
	}

	// ---- registration and validation ----

	@Test
	void aCycleOfDependenciesIsAStartupError() {
		FeatureType a = FeatureType.builder(Id.parse("test:a"), GeometryKind.POINT).need(NeedSpec.require(Id.parse("test:b"))).build();
		FeatureType b = FeatureType.builder(Id.parse("test:b"), GeometryKind.POINT).need(NeedSpec.require(Id.parse("test:a"))).build();
		RegistryException e = assertThrows(RegistryException.class, () -> registry(a, b));
		assertTrue(e.getMessage().contains("test:a") && e.getMessage().contains("test:b"), e.getMessage());
	}

	@Test
	void anUnknownDependencyOrConditionIsAStartupError() {
		FeatureType a = FeatureType.builder(Id.parse("test:a"), GeometryKind.POINT).need(NeedSpec.require(Id.parse("test:missing"))).build();
		assertTrue(assertThrows(RegistryException.class, () -> registry(a)).getMessage().contains("test:missing"));
		FeatureType c = FeatureType.builder(Id.parse("test:c"), GeometryKind.POINT).condition(ConditionSpec.of(Id.parse("test:nothing"))).build();
		assertTrue(assertThrows(RegistryException.class, () -> registry(c)).getMessage().contains("test:nothing"));
	}

	@Test
	void theValidatorRefusesUnknownConditionsAndParametersOutOfRange() {
		ExtensionRegistry reg = registry();
		PlanDocument unknown = DocumentText.parse("world size=4096 seed=1\nfeature v test:hamlet\n  at 0 0\n  condition test:nothing\n", 1, null);
		assertTrue(DocumentValidator.validate(unknown, reg).stream().anyMatch(m -> m.text().key().equals("validation.unknown_condition")));
		PlanDocument range = DocumentText.parse("world size=4096 seed=1\nfeature v test:hamlet\n  at 0 0\n  condition test:east_of x=99999\n", 1, reg);
		assertTrue(DocumentValidator.validate(range, reg).stream().anyMatch(m -> m.text().key().equals("validation.condition_param_out_of_range")));
		PlanDocument arity = DocumentText.parse("world size=4096 seed=1\nfeature v test:hamlet\n  at 0 0\n  condition plannedworld:not\n  end\n", 1, reg);
		assertTrue(DocumentValidator.validate(arity, reg).stream().anyMatch(m -> m.text().key().equals("validation.condition_not_arity")));
		assertThrows(PlanValidationException.class, () -> PlanRunner.run(range, reg, 1));
	}

	// ---- document formats ----

	@Test
	void conditionsAndChildrenSurviveBinaryAndTextRoundTrips() {
		ExtensionRegistry reg = registry();
		PlanDocument doc = DocumentText.parse("""
				world size=4096 seed=1
				feature v test:hamlet
				  at 100 100
				  condition test:east_of x=5
				feature v/s1 test:slot in=v
				  circle 160 100 r=5
				feature v/smithy test:blacksmith in=v/s1 generated=gen must_have
				  at 0 0
				  condition plannedworld:any
				    condition test:never
				    condition plannedworld:not
				      condition test:east_of x=1
				    end
				  end
				""", 1, reg);
		Feature smithy = doc.features().get(0).children().get(0).children().get(0);
		assertEquals(1, smithy.conditions().size());
		assertEquals(2, smithy.conditions().get(0).children().size());
		assertEquals(doc, DocumentCodec.decode(DocumentCodec.encode(doc)));
		assertEquals(doc, DocumentText.parse(DocumentText.export(doc), 1, reg));
		assertEquals(DocumentCodec.checksum(doc), DocumentCodec.checksum(DocumentCodec.decode(DocumentCodec.encode(doc))));
	}

	@Test
	void aDocumentWithoutConditionsKeepsItsBytes() {
		// Only features with conditions write the new field: older documents keep their checksum
		PlanDocument doc = Fixtures.sampleDocument();
		assertEquals(doc, DocumentCodec.decode(DocumentCodec.encode(doc)));
		assertTrue(doc.features().stream().allMatch(f -> f.conditions().isEmpty()));
	}

	// ---- order and determinism ----

	@Test
	void theResultIsTheSameForAnyThreadCountAndExtensionOrder() {
		String plan = """
				feature v test:hamlet
				  at 100 100
				feature v/s1 test:slot in=v
				  circle 100 100 r=5
				feature v/s2 test:slot in=v
				  circle 160 100 r=5
				feature v/m test:market in=v/s1
				  at 0 0
				feature v/smithy test:blacksmith in=v/s2
				  at 0 0
				feature w test:hamlet
				  at -500 0
				feature w/s1 test:slot in=w
				  circle -440 0 r=5
				feature w/smithy test:blacksmith in=w/s1 generated=gen
				  at 0 0
				""";
		String reference = null;
		for (int threads : new int[] {1, 4}) {
			PlanResult r = run(registry(), plan, threads);
			String text = DocumentText.export(r.resolved().document()) + r.resolved().all().stream()
					.map(f -> f.placed().feature().id() + f.status()).toList() + r.messages();
			if (reference == null) {
				reference = text;
			}
			assertEquals(reference, text);
		}
	}

	@Test
	void theResolutionRunsAfterTheWritersOfItsFieldsAndBeforeTheStagesThatNameIt() {
		Id fieldA = Id.parse("test:a");
		Stage writer = new Stage() {
			@Override
			public Id id() {
				return Id.parse("test:writer");
			}

			@Override
			public Set<Id> writesFields() {
				return Set.of(fieldA);
			}

			@Override
			public void run(StageContext c) {
				c.field(fieldA).set(0, 0, 7);
			}
		};
		Condition reader = new Condition() {
			@Override
			public Id id() {
				return Id.parse("test:reads_a");
			}

			@Override
			public Set<Id> readsFields() {
				return Set.of(fieldA);
			}

			@Override
			public ConditionResult evaluate(ConditionContext c, ConditionSpec spec) {
				return c.field(fieldA).get(0, 0) == 7 ? ConditionResult.pass() : ConditionResult.fail(LocalizedText.of("test.not_seven"));
			}
		};
		Stage later = new Stage() {
			@Override
			public Id id() {
				return Id.parse("test:later");
			}

			@Override
			public Set<Id> writesFields() {
				return Set.of(fieldA);
			}

			@Override
			public Set<Id> runsAfter() {
				return Set.of(StandardStages.RESOLVE);
			}

			@Override
			public void run(StageContext c) {
				assertNotNull(c.resolved());
				c.field(fieldA).set(0, 0, 99);
			}
		};
		Extension ext = Fixtures.extension("test:order", r -> {
			r.field(new FieldDef(fieldA, 8, 0));
			r.stage(writer);
			r.stage(later);
			r.condition(reader);
			r.featureType(FeatureType.builder(Id.parse("test:thing"), GeometryKind.POINT).condition(ConditionSpec.of(reader.id())).build());
		});
		ExtensionRegistry reg = ExtensionRegistry.of(List.of(ext));
		assertEquals(List.of("test:writer", "plannedworld:resolve", "test:later"), reg.stagesInOrder().stream().map(s -> s.id().toString()).toList());
		PlanResult r = PlanRunner.run(DocumentText.parse("world size=4096 seed=1\nfeature t test:thing generated=gen\n  at 0 0\n", 1, reg), reg, 1);
		assertTrue(r.resolved().byId("t").orElseThrow().active(), "The condition saw the value of the writer before the later stage");
		assertEquals(99, r.fields().get(fieldA).get(0, 0));
	}

	@Test
	void aStageBeforeTheResolutionCannotAskForItsResult() {
		Stage early = new Stage() {
			@Override
			public Id id() {
				return Id.parse("aaa:early");
			}

			@Override
			public Set<Id> runsAfter() {
				return Set.of();
			}

			@Override
			public void run(StageContext c) {
				c.resolved();
			}
		};
		ExtensionRegistry reg = ExtensionRegistry.of(List.of(Fixtures.extension("test:order", r -> r.stage(early))));
		assertThrows(IllegalStateException.class, () -> PlanRunner.run(PlanDocument.empty(4096, 1), reg, 1));
	}
}
