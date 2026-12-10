package io.github.sirgodless.plannedworld.core.resolve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.FeatureType.GeometryKind;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.registry.RegistryException;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Tiers, the assignment of areas by containment and the direction of dependencies (milestone 9a). */
class TierTest {

	static final Id LAND = Id.parse("test:land");
	static final Id REGION = Id.parse("test:region");
	static final Id TOWN = Id.parse("test:town");
	static final Id WELL = Id.parse("test:well");

	static FeatureType land() {
		return FeatureType.builder(LAND, GeometryKind.POLYGON).tier(Tiers.CONTINENT).build();
	}

	static FeatureType region() {
		return FeatureType.builder(REGION, GeometryKind.POLYGON).tier(Tiers.LANDFORM).build();
	}

	static FeatureType town() {
		return FeatureType.builder(TOWN, GeometryKind.POINT).influenceRadius(50).tier(Tiers.SETTLEMENT).tags("settlement").build();
	}

	static ExtensionRegistry registry(FeatureType... more) {
		return ExtensionRegistry.of(List.of(Fixtures.extension("test:tiers", r -> {
			r.featureType(land());
			r.featureType(region());
			r.featureType(town());
			for (FeatureType t : more) {
				r.featureType(t);
			}
			r.condition(new ResolveTest.Never());
		})));
	}

	static final String PLAN = """
			feature world test:land
			  area
			  v -1500 -1500
			  v 1500 -1500
			  v 1500 1500
			  v -1500 1500
			feature hills test:region
			  area
			  v 0 0
			  v 1000 0
			  v 1000 1000
			  v 0 1000
			feature peak test:region
			  area
			  v 200 200
			  v 600 200
			  v 600 600
			  v 200 600
			feature inpeak test:town
			  at 400 400
			feature inhills test:town
			  at 800 800
			feature onland test:town
			  at -800 -800
			feature atsea test:town
			  at 1900 1900
			""";

	static Optional<String> area(PlanResult r, String id) {
		return ResolveTest.feature(r, id).area();
	}

	@Test
	void aPointIsAssignedToTheMostSpecificAreaThatContainsIt() {
		PlanResult r = ResolveTest.run(registry(), PLAN, 1);
		assertEquals(Optional.of("peak"), area(r, "inpeak"));
		assertEquals(Optional.of("hills"), area(r, "inhills"));
		assertEquals(Optional.of("world"), area(r, "onland"));
		assertEquals(Optional.empty(), area(r, "atsea"), "in the ocean there is no parent");
		assertEquals(Optional.empty(), area(r, "world"), "areas themselves have no area");
		assertTrue(r.messages().isEmpty(), r.messages().toString());
	}

	@Test
	void aFeatureWithTheParentOfItsOwnKeepsIt() {
		FeatureType part = FeatureType.builder(WELL, GeometryKind.POINT).binding(FeatureType.Binding.BOUND).attachesTo("tag:settlement")
				.tier(Tiers.SETTLEMENT).build();
		PlanResult r = ResolveTest.run(registry(part), PLAN + """
				feature inpeak/well test:well in=inpeak
				  at 5 5
				""", 1);
		assertEquals(Optional.empty(), area(r, "inpeak/well"));
	}

	@Test
	void aFeatureWithoutATierGetsNoArea() {
		FeatureType rock = FeatureType.builder(Id.parse("test:rock"), GeometryKind.POINT).build();
		PlanResult r = ResolveTest.run(registry(rock), PLAN + """
				feature rock1 test:rock
				  at 400 400
				""", 1);
		assertEquals(Optional.empty(), area(r, "rock1"));
	}

	@Test
	void aGeneratedFeatureIsRemovedWithItsAreaAndAHandPlacedOneStaysWithAWarning() {
		String plan = """
				feature world test:land
				  area
				  v -1500 -1500
				  v 1500 -1500
				  v 1500 1500
				  v -1500 1500
				feature hills test:region generated=test
				  condition test:never
				  area
				  v 0 0
				  v 1000 0
				  v 1000 1000
				  v 0 1000
				feature generatedtown test:town generated=test
				  at 400 400
				feature handtown test:town
				  at 500 500
				feature outsidetown test:town generated=test
				  at -400 -400
				""";
		PlanResult r = ResolveTest.run(registry(), plan, 1);
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, ResolveTest.feature(r, "hills").status());
		assertEquals(ResolvedFeature.Status.NOT_GENERATED, ResolveTest.feature(r, "generatedtown").status());
		assertTrue(ResolveTest.keys(r, Message.Severity.NOT_GENERATED, "generatedtown").contains("resolve.not_generated"));
		assertEquals(ResolvedFeature.Status.ACTIVE, ResolveTest.feature(r, "handtown").status());
		assertTrue(ResolveTest.keys(r, Message.Severity.WARNING, "handtown").contains("resolve.not_met"));
		assertEquals(ResolvedFeature.Status.ACTIVE, ResolveTest.feature(r, "outsidetown").status());
		assertEquals(Optional.of("world"), area(r, "outsidetown"));
	}

	@Test
	void theAssignmentSurvivesTheResolutionFile() {
		PlanResult r = ResolveTest.run(registry(), PLAN, 1);
		ExtensionRegistry reg = registry();
		byte[] bytes = ResolvedFile.encode(r.resolved(), r.messages());
		var back = ResolvedFile.decode(bytes, reg);
		assertEquals(Optional.of("peak"), back.plan().byId("inpeak").orElseThrow().area());
		assertEquals(Optional.empty(), back.plan().byId("atsea").orElseThrow().area());
	}

	@Test
	void theResultDoesNotDependOnTheThreadCount() {
		assertEquals(ResolveTest.run(registry(), PLAN, 1).fieldsChecksum(), ResolveTest.run(registry(), PLAN, 4).fieldsChecksum());
	}

	@Test
	void dependenciesOnAFinerLevelAreRefused() {
		FeatureType hermit = FeatureType.builder(Id.parse("test:hermit"), GeometryKind.POINT).tier(Tiers.DETAIL)
				.need(NeedSpec.require(TOWN)).build();
		RegistryException e = assertThrows(RegistryException.class, () -> registry(hermit));
		assertTrue(e.getMessage().contains("may only need the same or a coarser level"), e.getMessage());
	}

	@Test
	void dependenciesOnTheSameOrACoarserLevelAreFine() {
		FeatureType shop = FeatureType.builder(Id.parse("test:shop"), GeometryKind.POINT).tier(Tiers.SETTLEMENT)
				.need(NeedSpec.require(TOWN)).build();
		FeatureType mayor = FeatureType.builder(Id.parse("test:mayor"), GeometryKind.POINT).tier(Tiers.SETTLEMENT)
				.need(NeedSpec.require(Id.parse("test:farm"))).build();
		FeatureType farm = FeatureType.builder(Id.parse("test:farm"), GeometryKind.POINT).tier(Tiers.DETAIL).build();
		FeatureType road = FeatureType.builder(Id.parse("test:road"), GeometryKind.POLYLINE).tier(Tiers.NETWORK)
				.need(NeedSpec.require(TOWN)).build();
		registry(shop, mayor, farm, road);
	}

	@Test
	void aPartMustNotBeAboveItsParent() {
		FeatureType flag = FeatureType.builder(Id.parse("test:flag"), GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("tag:settlement").tier(Tiers.LANDFORM).build();
		RegistryException e = assertThrows(RegistryException.class, () -> registry(flag));
		assertTrue(e.getMessage().contains("must not be above its parent"), e.getMessage());
	}

	@Test
	void typesWithoutATierAreExempt() {
		FeatureType any = FeatureType.builder(Id.parse("test:any"), GeometryKind.POINT).need(NeedSpec.require(TOWN)).build();
		registry(any);
	}

	@Test
	void phasesFollowFromTiers() {
		assertEquals(0, Tiers.phaseOf(Tiers.CONTINENT));
		assertEquals(1, Tiers.phaseOf(Tiers.LANDFORM));
		assertEquals(3, Tiers.phaseOf(Tiers.SETTLEMENT));
		assertEquals(0, Tiers.phaseOf(Tiers.NONE));
		assertThrows(IllegalArgumentException.class, () -> FeatureType.builder(Id.parse("test:x"), GeometryKind.POINT).tier(10).build());
	}
}
