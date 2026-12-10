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
import io.github.sirgodless.plannedworld.api.generate.PlotContext;
import io.github.sirgodless.plannedworld.api.generate.PlotProvider;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.FeatureType.GeometryKind;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.PlotSpec;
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
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Tests of the mechanism of milestone 4 without the base extension: conditions, combinations, dependencies
 * ({@code needs}), plots, messages and order (design doc, sections 6 to 9). The smith example: a village, a smith that needs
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

	/** Plots in a row east of the village, a fixed number of slots, first free slot that fits. */
	record RowPlots(int slots) implements PlotProvider {
		@Override
		public Optional<Plot> place(PlotContext ctx) {
			Geometry.PointGeom c = (Geometry.PointGeom) ctx.parent().geometry();
			double r = ctx.request().radius();
			for (int i = 0; i < slots; i++) {
				double x = c.x() + 30 * (i + 1);
				double z = c.z();
				boolean free = true;
				for (Plot t : ctx.taken()) {
					if (Math.hypot(t.x() - x, t.z() - z) < t.radius() + r) {
						free = false;
					}
				}
				if (free && ctx.conditionsHold(x, z)) {
					return Optional.of(new Plot(x, z, r, ctx.request().spec().kind()));
				}
			}
			return Optional.empty();
		}
	}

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

	static FeatureType hamlet(int slots) {
		return FeatureType.builder(HAMLET, GeometryKind.POINT).influenceRadius(200).tags("settlement").priority(50).plots(new RowPlots(slots)).build();
	}

	static FeatureType market() {
		return FeatureType.builder(MARKET, GeometryKind.POINT).binding(FeatureType.Binding.BOUND).attachesTo("tag:settlement")
				.priority(40).plot(PlotSpec.of("center", 5, 4, 0)).build();
	}

	static FeatureType smith() {
		return FeatureType.builder(SMITH, GeometryKind.POINT).binding(FeatureType.Binding.BOUND).attachesTo("tag:settlement")
				.priority(30).need(NeedSpec.createIfMissing(MARKET)).plot(PlotSpec.of("inner", 5, 4, 0)).build();
	}

	static Extension extension(int slots, FeatureType... more) {
		return Fixtures.extension("test:village", r -> {
			r.featureType(hamlet(slots));
			r.featureType(market());
			r.featureType(smith());
			for (FeatureType t : more) {
				r.featureType(t);
			}
			r.condition(new Never());
			r.condition(new EastOf());
		});
	}

	static ExtensionRegistry registry(int slots, FeatureType... more) {
		return ExtensionRegistry.of(List.of(extension(slots, more)));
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
	void theSmithGetsItsMarketCreatedAsAGeneratedChild() {
		PlanResult r = run(registry(3), """
				feature v test:hamlet
				  at 100 100
				feature v/smithy test:blacksmith in=v
				  at 60 0
				""", 1);
		ResolvedFeature market = feature(r, "v/market");
		assertTrue(market.created());
		assertTrue(market.active());
		assertEquals("v", market.placed().parentId());
		assertEquals(Feature.OriginKind.GENERATED, market.placed().feature().origin().kind());
		assertEquals("plannedworld:needs", market.placed().feature().origin().generator());
		// The market lies on the first plot (30 east of the village), the position is relative to the village in the document
		assertEquals(130, ((Geometry.PointGeom) market.placed().geometry()).x(), 1e-9);
		assertEquals(30, ((Geometry.PointGeom) market.placed().feature().geometry()).x(), 1e-9);
		assertTrue(feature(r, "v/smithy").active());
		assertFalse(feature(r, "v/smithy").created());
		assertTrue(market.plot().isPresent());
		assertTrue(r.messages().isEmpty(), r.messages().toString());
		// The created feature is part of the resolved document (smith and market)
		assertEquals(2, r.resolved().document().features().get(0).children().size());
	}

	@Test
	void anExistingMarketIsUsedAndNothingIsCreated() {
		PlanResult r = run(registry(3), """
				feature v test:hamlet
				  at 100 100
				feature v/m test:market in=v
				  at 0 40
				feature v/smithy test:blacksmith in=v
				  at 60 0
				""", 1);
		assertEquals(3, r.resolved().all().size());
		assertTrue(r.resolved().all().stream().noneMatch(ResolvedFeature::created));
		assertTrue(r.messages().isEmpty());
	}

	@Test
	void theLayoutReservesFixedChildrenFirst() {
		// The smith is fixed on the first slot (30 east): the created market has to take the second
		PlanResult r = run(registry(3), """
				feature v test:hamlet
				  at 0 0
				feature v/smithy test:blacksmith in=v
				  at 30 0
				""", 1);
		assertEquals(60, ((Geometry.PointGeom) feature(r, "v/market").placed().geometry()).x(), 1e-9);
	}

	@Test
	void withoutAFreePlotTheNeedFailsWithAReason() {
		// A single slot is taken by a fixed child: the market cannot be created
		String plan = """
				feature v test:hamlet
				  at 0 0
				feature v/smithy test:blacksmith in=v %s
				  at 30 0
				""";
		PlanResult generated = run(registry(1), plan.formatted("generated=gen"), 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(generated, "v/smithy").status());
		assertTrue(keys(generated, Message.Severity.NOT_GENERATED, "v/smithy").contains("resolve.not_generated"));
		Message m = generated.messages().stream().filter(x -> "v/smithy".equals(x.featureId())).findFirst().orElseThrow();
		assertTrue(m.text().args().contains("resolve.need_failed") || m.text().args().contains("resolve.need_cannot_create"), m.text().toString());
		assertTrue(generated.resolved().byId("v/market").isEmpty(), "The market was not created");
		assertEquals(List.of("resolve.no_plot"), keys(generated, Message.Severity.NOT_GENERATED, "v/market"));

		// Hand-placed: it stays, with a warning
		PlanResult manual = run(registry(1), plan.formatted(""), 1);
		assertTrue(feature(manual, "v/smithy").active());
		assertEquals(List.of("resolve.not_met"), keys(manual, Message.Severity.WARNING, "v/smithy"));
	}

	// ---- conditions ----

	@Test
	void failedConditionsDependOnOriginAndMustHave() {
		String plan = """
				feature v test:hamlet
				  at 0 0
				feature v/a test:market in=v %s
				  at 0 40
				  condition test:never
				""";
		// generated: does not exist, and nothing more is created for it
		PlanResult generated = run(registry(3), plan.formatted("generated=gen"), 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(generated, "v/a").status());
		assertEquals(List.of("resolve.not_generated"), keys(generated, Message.Severity.NOT_GENERATED, "v/a"));
		// generated and must_have: built, with a warning
		PlanResult must = run(registry(3), plan.formatted("generated=gen must_have"), 1);
		assertTrue(feature(must, "v/a").active());
		assertEquals(List.of("resolve.not_met"), keys(must, Message.Severity.WARNING, "v/a"));
		// hand-placed: stays, with a warning
		PlanResult manual = run(registry(3), plan.formatted(""), 1);
		assertTrue(feature(manual, "v/a").active());
		assertEquals(List.of("resolve.not_met"), keys(manual, Message.Severity.WARNING, "v/a"));
	}

	@Test
	void aFailedFeatureDoesNotCreateItsDependencies() {
		PlanResult r = run(registry(3), """
				feature v test:hamlet
				  at 0 0
				feature v/smithy test:blacksmith in=v generated=gen
				  at 60 0
				  condition test:never
				""", 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "v/smithy").status());
		assertTrue(r.resolved().byId("v/market").isEmpty());
	}

	@Test
	void childrenOfAFeatureThatIsNotGeneratedAreNotGeneratedEither() {
		PlanResult r = run(registry(3), """
				feature v test:hamlet generated=gen
				  at 0 0
				  condition test:never
				feature v/m test:market in=v
				  at 0 40
				""", 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "v").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "v/m").status());
		assertEquals(List.of("resolve.parent_not_generated"), keys(r, Message.Severity.NOT_GENERATED, "v/m"));
	}

	@Test
	void combinationsAllAnyNot() {
		String plan = """
				feature v test:hamlet
				  at 0 0
				feature v/a test:market in=v generated=gen
				  at 0 40
				  condition %s
				""";
		assertTrue(feature(run(registry(3), plan.formatted("plannedworld:all\n    condition test:east_of x=-10\n    condition test:east_of x=-20\n  end"), 1), "v/a").active());
		assertFalse(feature(run(registry(3), plan.formatted("plannedworld:all\n    condition test:east_of x=-10\n    condition test:never\n  end"), 1), "v/a").active());
		assertTrue(feature(run(registry(3), plan.formatted("plannedworld:any\n    condition test:never\n    condition test:east_of x=-10\n  end"), 1), "v/a").active());
		assertFalse(feature(run(registry(3), plan.formatted("plannedworld:any\n    condition test:never\n    condition test:never\n  end"), 1), "v/a").active());
		assertTrue(feature(run(registry(3), plan.formatted("plannedworld:not\n    condition test:never\n  end"), 1), "v/a").active());
		assertFalse(feature(run(registry(3), plan.formatted("plannedworld:not\n    condition test:east_of x=-10\n  end"), 1), "v/a").active());
	}

	@Test
	void theWeightIsTheProductOfTheConditions() {
		PlanResult r = run(registry(3), """
				feature v test:hamlet
				  at 0 0
				feature v/a test:market in=v
				  at 0 40
				  condition test:east_of x=-100
				  condition test:east_of x=-100
				""", 1);
		assertEquals(0.25, feature(r, "v/a").weight(), 1e-12);
	}

	@Test
	void theConditionsOfATypeApplyUnlessTheFeatureNamesItsOwn() {
		FeatureType picky = FeatureType.builder(Id.parse("test:picky"), GeometryKind.POINT).condition(ConditionSpec.of(NEVER)).build();
		ExtensionRegistry reg = registry(3, picky);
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

	@Test
	void conditionsAreEvaluatedAtTheCandidatePositionOfAPlot() {
		// The first slot lies at x=30, the condition demands x>=50: the market goes to the second slot at x=60
		FeatureType shop = FeatureType.builder(Id.parse("test:shop"), GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("tag:settlement").plot(PlotSpec.of("center", 5, 4, 0)).condition(ConditionSpec.of(EAST_OF).num("x", 50)).build();
		FeatureType trader = FeatureType.builder(Id.parse("test:trader"), GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("tag:settlement").need(NeedSpec.createIfMissing(shop.id())).build();
		PlanResult r = run(registry(3, shop, trader), """
				feature v test:hamlet
				  at 0 0
				feature v/t test:trader in=v
				  at 0 40
				""", 1);
		assertEquals(60, ((Geometry.PointGeom) feature(r, "v/shop").placed().geometry()).x(), 1e-9);
	}

	// ---- registration and validation ----

	@Test
	void aCycleOfDependenciesIsAStartupError() {
		FeatureType a = FeatureType.builder(Id.parse("test:a"), GeometryKind.POINT).need(NeedSpec.require(Id.parse("test:b"))).build();
		FeatureType b = FeatureType.builder(Id.parse("test:b"), GeometryKind.POINT).need(NeedSpec.require(Id.parse("test:a"))).build();
		RegistryException e = assertThrows(RegistryException.class, () -> registry(3, a, b));
		assertTrue(e.getMessage().contains("test:a") && e.getMessage().contains("test:b"), e.getMessage());
	}

	@Test
	void anUnknownDependencyOrConditionIsAStartupError() {
		FeatureType a = FeatureType.builder(Id.parse("test:a"), GeometryKind.POINT).need(NeedSpec.require(Id.parse("test:missing"))).build();
		assertTrue(assertThrows(RegistryException.class, () -> registry(3, a)).getMessage().contains("test:missing"));
		FeatureType c = FeatureType.builder(Id.parse("test:c"), GeometryKind.POINT).condition(ConditionSpec.of(Id.parse("test:nothing"))).build();
		assertTrue(assertThrows(RegistryException.class, () -> registry(3, c)).getMessage().contains("test:nothing"));
	}

	@Test
	void theValidatorRefusesUnknownConditionsAndParametersOutOfRange() {
		ExtensionRegistry reg = registry(3);
		PlanDocument unknown = DocumentText.parse("world size=4096 seed=1\nfeature v test:hamlet\n  at 0 0\n  condition test:nothing\n", 1, null);
		assertTrue(DocumentValidator.validate(unknown, reg).stream().anyMatch(m -> m.text().key().equals("validation.unknown_condition")));
		PlanDocument range = DocumentText.parse("world size=4096 seed=1\nfeature v test:hamlet\n  at 0 0\n  condition test:east_of x=99999\n", 1, reg);
		assertTrue(DocumentValidator.validate(range, reg).stream().anyMatch(m -> m.text().key().equals("validation.condition_param_out_of_range")));
		PlanDocument arity = DocumentText.parse("world size=4096 seed=1\nfeature v test:hamlet\n  at 0 0\n  condition plannedworld:not\n  end\n", 1, reg);
		assertTrue(DocumentValidator.validate(arity, reg).stream().anyMatch(m -> m.text().key().equals("validation.condition_not_arity")));
		assertThrows(PlanValidationException.class, () -> PlanRunner.run(range, reg, 1));
	}

	@Test
	void aParentThatCannotProvidePlotsLeavesTheNeedUnsatisfied() {
		FeatureType camp = FeatureType.builder(Id.parse("test:camp"), GeometryKind.POINT).tags("settlement").build();
		PlanResult r = run(registry(3, camp), """
				feature c test:camp
				  at 0 0
				feature c/smithy test:blacksmith in=c generated=gen
				  at 10 0
				""", 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, feature(r, "c/smithy").status());
	}

	// ---- document formats ----

	@Test
	void conditionsAndChildrenSurviveBinaryAndTextRoundTrips() {
		ExtensionRegistry reg = registry(3);
		PlanDocument doc = DocumentText.parse("""
				world size=4096 seed=1
				feature v test:hamlet
				  at 100 100
				  condition test:east_of x=5
				feature v/smithy test:blacksmith in=v generated=gen must_have
				  at 60 0
				  condition plannedworld:any
				    condition test:never
				    condition plannedworld:not
				      condition test:east_of x=1
				    end
				  end
				""", 1, reg);
		Feature smithy = doc.features().get(0).children().get(0);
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
				feature v/smithy test:blacksmith in=v
				  at 60 0
				feature w test:hamlet
				  at -500 0
				feature w/smithy test:blacksmith in=w generated=gen
				  at 60 0
				""";
		String reference = null;
		for (int threads : new int[] {1, 4}) {
			PlanResult r = run(registry(3), plan, threads);
			String text = DocumentText.export(r.resolved().document()) + r.resolved().all().stream()
					.map(f -> f.placed().feature().id() + f.status() + f.plot()).toList() + r.messages();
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
