package io.github.sirgodless.plannedworld.core.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.core.Fixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RegistryTest {

	private static Stage stage(String id, Set<String> reads, Set<String> writes, Set<String> after) {
		return new Stage() {
			@Override
			public Id id() {
				return Id.parse(id);
			}

			@Override
			public Set<Id> readsFields() {
				return reads.stream().map(Id::parse).collect(java.util.stream.Collectors.toSet());
			}

			@Override
			public Set<Id> writesFields() {
				return writes.stream().map(Id::parse).collect(java.util.stream.Collectors.toSet());
			}

			@Override
			public Set<Id> runsAfter() {
				return after.stream().map(Id::parse).collect(java.util.stream.Collectors.toSet());
			}

			@Override
			public void run(StageContext context) {
			}
		};
	}

	private static Extension fieldsAndStages() {
		return Fixtures.extension("test:stages", r -> {
			r.field(new FieldDef(Id.parse("test:a"), 8, 0));
			r.field(new FieldDef(Id.parse("test:b"), 8, 0));
			r.stage(stage("test:s3", Set.of("test:b"), Set.of(), Set.of()));
			r.stage(stage("test:s1", Set.of(), Set.of("test:a"), Set.of()));
			r.stage(stage("test:s2", Set.of("test:a"), Set.of("test:b"), Set.of()));
			r.stage(stage("test:s0", Set.of(), Set.of(), Set.of("test:s3")));
		});
	}

	@Test
	void stagesFollowFieldDependenciesThenIds() {
		ExtensionRegistry reg = ExtensionRegistry.of(List.of(fieldsAndStages()));
		List<String> order = reg.stagesInOrder().stream().map(s -> s.id().toString()).toList();
		assertEquals(List.of("plannedworld:resolve", "test:s1", "test:s2", "test:s3", "test:s0"), order);
	}

	@Test
	void resultDoesNotDependOnLoadOrderOfExtensions() {
		List<Extension> exts = List.of(
				Fixtures.extension("a:one", Fixtures.village()),
				Fixtures.extension("b:two", FeatureType.builder(Id.parse("b:thing"), FeatureType.GeometryKind.POINT).build()),
				fieldsAndStages());
		List<String> expected = null;
		for (int seed = 0; seed < 6; seed++) {
			List<Extension> shuffled = new ArrayList<>(exts);
			java.util.Collections.shuffle(shuffled, new java.util.Random(seed));
			ExtensionRegistry reg = ExtensionRegistry.of(shuffled);
			List<String> now = new ArrayList<>();
			reg.types().forEach(t -> now.add(t.id().toString()));
			reg.stagesInOrder().forEach(s -> now.add(s.id().toString()));
			reg.extensions().forEach(e -> now.add(e.id() + "@" + e.version()));
			if (expected == null) {
				expected = now;
			}
			assertEquals(expected, now);
		}
	}

	@Test
	void duplicateTypeNamesBothExtensions() {
		RegistryException e = assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(
				Fixtures.extension("a:one", Fixtures.village()), Fixtures.extension("b:two", Fixtures.village()))));
		assertEquals("b:two", e.extension());
		assertTrue(e.getMessage().contains("a:one"));
	}

	@Test
	void stageCycleIsAnError() {
		Extension cyc = Fixtures.extension("test:cyc", r -> {
			r.field(new FieldDef(Id.parse("test:a"), 8, 0));
			r.field(new FieldDef(Id.parse("test:b"), 8, 0));
			r.stage(stage("test:x", Set.of("test:b"), Set.of("test:a"), Set.of()));
			r.stage(stage("test:y", Set.of("test:a"), Set.of("test:b"), Set.of()));
		});
		RegistryException e = assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(cyc)));
		assertTrue(e.getMessage().contains("test:x") && e.getMessage().contains("test:y"));
	}

	@Test
	void unknownFieldOrStageIsAnError() {
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:bad",
				r -> r.stage(stage("test:s", Set.of("test:nope"), Set.of(), Set.of()))))));
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:bad",
				r -> r.stage(stage("test:s", Set.of(), Set.of(), Set.of("test:nope")))))));
	}

	@Test
	void invalidSchemasAreAnError() {
		FeatureType.ParamSpec badRange = FeatureType.ParamSpec.number("p", 10, 1, 5);
		FeatureType.ParamSpec outside = FeatureType.ParamSpec.number("p", 1, 10, 50);
		for (FeatureType.ParamSpec spec : List.of(badRange, outside)) {
			FeatureType t = FeatureType.builder(Id.parse("test:t"), FeatureType.GeometryKind.POINT).param(spec).build();
			assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:bad", t))));
		}
		FeatureType dup = FeatureType.builder(Id.parse("test:t"), FeatureType.GeometryKind.POINT)
				.param(FeatureType.ParamSpec.number("p", 1, 10, 5)).param(FeatureType.ParamSpec.number("p", 1, 10, 5)).build();
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:bad", dup))));
	}

	@Test
	void boundTypeNeedsAParentAndAttachTargetsMustExist() {
		FeatureType orphan = FeatureType.builder(Id.parse("test:o"), FeatureType.GeometryKind.POINT)
				.binding(FeatureType.Binding.BOUND).build();
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:bad", orphan))));
		FeatureType ghost = FeatureType.builder(Id.parse("test:g"), FeatureType.GeometryKind.POINT).attachesTo("test:missing").build();
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:bad", ghost))));
	}

	@Test
	void missingExtensionNamesTheExtension() {
		ExtensionRegistry reg = Fixtures.testRegistry();
		PlanDocument doc = PlanDocument.empty(1000, 1).withExtensions(List.of(
				new PlanDocument.ExtensionRef(Id.parse("test:world"), "1.0"),
				new PlanDocument.ExtensionRef(Id.parse("volcano:core"), "2.3")));
		MissingExtensionException e = assertThrows(MissingExtensionException.class, () -> reg.requireExtensions(doc));
		assertEquals("volcano:core", e.extension());
		assertTrue(e.getMessage().contains("volcano:core"));
	}

	@Test
	void partsOfListsTypesByAttachRules() {
		ExtensionRegistry reg = Fixtures.testRegistry();
		assertEquals(List.of(Fixtures.SMITH), reg.partsOf(Fixtures.VILLAGE).stream().map(FeatureType::id).toList());
		assertTrue(reg.partsOf(Fixtures.RIVER).isEmpty());
	}
}
