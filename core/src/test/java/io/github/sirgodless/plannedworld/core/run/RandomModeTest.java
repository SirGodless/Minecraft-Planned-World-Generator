package io.github.sirgodless.plannedworld.core.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.bake.BakedPlan;
import io.github.sirgodless.plannedworld.core.bake.PlanBaker;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.registry.RegistryException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Random mode (milestone 5): the seed produces features of the document before it is baked. */
class RandomModeTest {

	static final String PLAN = """
			world size=8192 seed=5
			random on
			feature mine plannedworld:lake
			  param radius=50
			  at 100 100
			""";

	static final ExtensionRegistry REG = ExtensionRegistry.of(List.of(new BaseExtension()));
	static PlanDocument input;
	static Generation.Result generated;

	@BeforeAll
	static void run() {
		input = DocumentText.parse(PLAN, 1, REG);
		generated = Generation.run(input, REG, BakeOptions.defaults(2));
	}

	static List<Feature> ofType(PlanDocument doc, String type) {
		return doc.features().stream().filter(f -> f.type().toString().equals(type)).toList();
	}

	/** The features of the type below a feature, at any depth. */
	static List<Feature> below(Feature f, String type) {
		List<Feature> out = new java.util.ArrayList<>();
		for (Feature c : f.children()) {
			if (c.type().toString().equals(type)) {
				out.add(c);
			}
			out.addAll(below(c, type));
		}
		return out;
	}

	@Test
	void withoutRandomModeTheDocumentStaysAsItIs() {
		PlanDocument off = input.withRandom(false);
		assertSame(off, Generation.run(off, REG, BakeOptions.defaults(1)).document());
	}

	@Test
	void theGeneratorsAddHillsLakesAndVillagesAndKeepWhatIsPlacedByHand() {
		PlanDocument doc = generated.document();
		assertTrue(ofType(doc, "plannedworld:hill").size() > 10, "hills: " + ofType(doc, "plannedworld:hill").size());
		assertTrue(ofType(doc, "plannedworld:lake").size() > 5);
		assertFalse(ofType(doc, "plannedworld:village").isEmpty());
		Feature mine = doc.features().stream().filter(f -> f.id().equals("mine")).findFirst().orElseThrow();
		assertEquals(input.features().get(0), mine, "The hand-placed lake is untouched");
		Set<String> ids = doc.features().stream().map(Feature::id).collect(Collectors.toSet());
		assertEquals(doc.features().size(), ids.size(), "IDs are unique");
		for (Feature f : doc.features()) {
			if (!f.id().equals("mine")) {
				assertEquals(Feature.OriginKind.GENERATED, f.origin().kind());
				assertTrue(f.origin().generator().startsWith("plannedworld:"), f.origin().generator());
			}
		}
		assertTrue(doc.random(), "The flag stays, so that the document can be baked again");
		long smiths = ofType(doc, "plannedworld:village").stream().filter(v -> !below(v, "plannedworld:smith").isEmpty()).count();
		assertTrue(smiths > 0, "Villages come with a smith in a plot");
		// A village wants a market and a smith by chance; a smith never stands without a market
		assertTrue(ofType(doc, "plannedworld:village").stream().anyMatch(v -> !below(v, "plannedworld:market").isEmpty()), "some village has a market");
		for (Feature v : ofType(doc, "plannedworld:village")) {
			if (!below(v, "plannedworld:smith").isEmpty()) {
				assertFalse(below(v, "plannedworld:market").isEmpty(), v.id() + " has a smith without a market");
			}
		}
		assertEquals(generated.document().features().stream().filter(f -> f.type().toString().equals("plannedworld:village")).count(),
				doc.features().stream().filter(f -> f.type().toString().equals("plannedworld:village")).count());
	}

	@Test
	void theResultDoesNotDependOnTheNumberOfThreads() {
		String one = DocumentCodec.checksum(Generation.run(input, REG, BakeOptions.defaults(1)).document());
		String four = DocumentCodec.checksum(Generation.run(input, REG, BakeOptions.defaults(4)).document());
		assertEquals(one, four);
		assertEquals(DocumentCodec.checksum(generated.document()), one);
	}

	/**
	 * Reference value: if it changes, the random mode creates a different world (like the checksums of the fields). A small
	 * world, because this test also runs in the interpreter, with C1 and with one core.
	 */
	@Test
	void theGeneratedDocumentChecksumStaysFixed() {
		PlanDocument small = DocumentText.parse("world size=4096 seed=5\nrandom on\n", 1, REG);
		Generation.Result r = Generation.run(small, REG, BakeOptions.defaults(2));
		assertEquals("58c6aff9ebddd4c719273d8999813a453a282a414b1a013f1b5d302e5499a665", DocumentCodec.checksum(r.document()));
		assertTrue(r.document().features().size() > 5);
	}

	@Test
	void runningItAgainOnItsOwnResultGivesTheSameDocument() {
		PlanDocument again = Generation.run(generated.document(), REG, BakeOptions.defaults(2)).document();
		assertEquals(DocumentCodec.checksum(generated.document()), DocumentCodec.checksum(again));
	}

	@Test
	void anotherSeedGivesAnotherDocument() {
		PlanDocument other = new PlanDocument(input.worldSize(), 6, input.dimensions(), input.extensions(), input.blocked(), true, input.features(), List.of());
		assertNotEquals(DocumentCodec.checksum(generated.document()), DocumentCodec.checksum(Generation.run(other, REG, BakeOptions.defaults(2)).document()));
	}

	@Test
	void lakesAndVillagesKeepTheirDistance() {
		PlanDocument doc = generated.document();
		List<Feature> water = ofType(doc, "plannedworld:lake");
		List<Feature> villages = ofType(doc, "plannedworld:village");
		List<Feature> hills = ofType(doc, "plannedworld:hill");
		for (int i = 0; i < water.size(); i++) {
			Feature a = water.get(i);
			for (int j = i + 1; j < water.size(); j++) {
				assertTrue(far(a, water.get(j)), a.id() + " and " + water.get(j).id() + " overlap");
			}
			for (Feature v : villages) {
				assertTrue(far(a, v), a.id() + " and " + v.id() + " overlap");
			}
			for (Feature h : hills) {
				assertTrue(far(a, h), a.id() + " and " + h.id() + " overlap");
			}
		}
		for (int i = 0; i < villages.size(); i++) {
			for (int j = i + 1; j < villages.size(); j++) {
				assertTrue(far(villages.get(i), villages.get(j)));
			}
		}
	}

	private static boolean far(Feature a, Feature b) {
		double ra = a.params().get("radius") instanceof io.github.sirgodless.plannedworld.api.model.ParamValue.Num n ? n.value() : 0;
		double rb = b.params().get("radius") instanceof io.github.sirgodless.plannedworld.api.model.ParamValue.Num n ? n.value() : 0;
		return GeometryMath.distance(a.geometry(), b.geometry()) >= ra + rb;
	}

	@Test
	void everyGeneratedVillageExistsInTheFinalPlan() {
		PlanResult r = PlanRunner.run(generated.document(), REG, 2);
		List<Feature> villages = ofType(generated.document(), "plannedworld:village");
		assertFalse(villages.isEmpty());
		for (Feature v : villages) {
			ResolvedFeature rf = r.resolved().byId(v.id()).orElseThrow();
			assertTrue(rf.active(), v.id() + " has to pass its own conditions in the final plan too");
			assertTrue(rf.weight() > 0);
			for (Feature smith : below(v, "plannedworld:smith")) {
				assertTrue(r.resolved().byId(smith.id()).orElseThrow().active(), smith.id() + " exists");
				assertFalse(below(v, "plannedworld:market").isEmpty(), "the smith has a market in its village");
			}
		}
		assertTrue(r.resolved().all().stream().noneMatch(x -> !x.active() && x.placed().feature().origin().generator().startsWith("plannedworld:")),
				"Everything that was generated exists: " + r.messages());
	}

	@Test
	void blockedTypesAreNotGenerated() {
		PlanDocument noSmiths = Generation.run(input.withBlocked(List.of("plannedworld:smith")), REG, BakeOptions.defaults(2)).document();
		assertFalse(ofType(noSmiths, "plannedworld:village").isEmpty());
		assertTrue(ofType(noSmiths, "plannedworld:village").stream().allMatch(v -> below(v, "plannedworld:smith").isEmpty()));
		PlanDocument blocked = input.withBlocked(List.of("plannedworld:village", "plannedworld:hill"));
		PlanDocument doc = Generation.run(blocked, REG, BakeOptions.defaults(2)).document();
		assertTrue(ofType(doc, "plannedworld:village").isEmpty());
		assertTrue(ofType(doc, "plannedworld:hill").isEmpty());
		assertFalse(ofType(doc, "plannedworld:lake").isEmpty());
		PlanDocument none = Generation.run(input.withBlocked(List.of("plannedworld:*")), REG, BakeOptions.defaults(2)).document();
		assertEquals(input.features(), none.features());
	}

	@Test
	void theDocumentSurvivesTheTextFormatAndTheBinaryFormat() {
		PlanDocument doc = generated.document();
		String text = DocumentText.export(doc);
		assertTrue(text.contains("random on"));
		assertTrue(text.contains("generated=plannedworld:hills"));
		PlanDocument back = DocumentText.parse(text, 1, REG);
		assertEquals(DocumentCodec.checksum(doc), DocumentCodec.checksum(back));
		assertEquals(DocumentCodec.checksum(doc), DocumentCodec.checksum(DocumentCodec.decode(DocumentCodec.encode(doc))));
		assertFalse(DocumentText.export(input.withRandom(false)).contains("random"), "Documents without the mode do not mention it");
	}

	@Test
	void bakingStoresTheGeneratedDocumentAndItsResolution(@TempDir Path dir) {
		var res = PlanBaker.bake(input, REG, dir.resolve("plan"), BakeOptions.defaults(2));
		try (BakedPlan plan = BakedPlan.open(dir.resolve("plan"), 64)) {
			assertEquals(DocumentCodec.checksum(generated.document()), DocumentCodec.checksum(plan.document()));
			var resolution = plan.resolved(REG).orElseThrow();
			assertTrue(resolution.plan().all().size() >= generated.document().features().size());
			assertEquals(res.documentChecksum(), plan.documentChecksum());
		}
	}

	@Test
	void continentsAreGeneratedFirstAndVillagesStandOnTheirLand() {
		PlanDocument doc = generated.document();
		List<Feature> continents = ofType(doc, "plannedworld:continent");
		assertFalse(continents.isEmpty());
		assertEquals("continent_01", continents.get(0).id());
		for (Feature c : continents) {
			assertEquals("plannedworld:continents", c.origin().generator());
			assertFalse(GeometryMath.selfIntersects((io.github.sirgodless.plannedworld.api.model.Geometry.Polygon) c.geometry()));
		}
		for (Feature v : ofType(doc, "plannedworld:village")) {
			assertTrue(continents.stream().anyMatch(c -> GeometryMath.contains(c.geometry(), v.geometry().anchorX(), v.geometry().anchorZ())),
					"village " + v.id() + " lies on a continent");
		}
	}

	@Test
	void theContinentsDoNotDependOnTheNumberOfThreads() {
		PlanDocument one = Generation.run(input, REG, BakeOptions.defaults(1)).document();
		PlanDocument four = Generation.run(input, REG, BakeOptions.defaults(4)).document();
		assertEquals(DocumentCodec.checksum(one), DocumentCodec.checksum(four));
	}

	@Test
	void aHandPlacedContinentReplacesTheGeneratedOnes() {
		String text = """
				world size=8192 seed=5
				random on
				feature mainland plannedworld:continent
				  area
				  v -2000 -2000
				  v 2000 -2000
				  v 2000 2000
				  v -2000 2000
				""";
		PlanDocument doc = Generation.run(DocumentText.parse(text, 1, REG), REG, BakeOptions.defaults(2)).document();
		assertEquals(1, ofType(doc, "plannedworld:continent").size());
		assertEquals("mainland", ofType(doc, "plannedworld:continent").get(0).id());
		assertFalse(ofType(doc, "plannedworld:hill").isEmpty(), "the other generators still run, on the hand-drawn land");
	}

	@Test
	void landformsAreGeneratedInsideTheContinents() {
		PlanDocument doc = generated.document();
		List<Feature> landforms = new java.util.ArrayList<>();
		for (String t : List.of("plannedworld:mountains", "plannedworld:plateau", "plannedworld:water_area")) {
			landforms.addAll(ofType(doc, t));
		}
		assertFalse(landforms.isEmpty(), "landforms of a generated world");
		assertFalse(ofType(doc, "plannedworld:mountains").isEmpty());
		assertTrue(ofType(doc, "plannedworld:plain").isEmpty(), "plains are the default and get no polygon");
		Set<String> ids = landforms.stream().map(Feature::id).collect(Collectors.toSet());
		assertEquals(landforms.size(), ids.size(), "ids are unique");
		for (Feature f : landforms) {
			assertEquals("plannedworld:landforms", f.origin().generator());
		}
	}

	@Test
	void landformsAreNotGeneratedWhenOneIsPlacedByHand() {
		String text = """
				world size=8192 seed=5
				random on
				feature ridge plannedworld:mountains
				  area
				  v -500 -500
				  v 500 -500
				  v 500 500
				  v -500 500
				""";
		PlanDocument doc = Generation.run(DocumentText.parse(text, 1, REG), REG, BakeOptions.defaults(2)).document();
		assertEquals(1, ofType(doc, "plannedworld:mountains").size());
		assertTrue(ofType(doc, "plannedworld:plateau").isEmpty());
		assertTrue(ofType(doc, "plannedworld:water_area").isEmpty());
	}

	@Test
	void landformsDoNotDependOnTheNumberOfThreads() {
		PlanDocument one = Generation.run(input, REG, BakeOptions.defaults(1)).document();
		assertEquals(DocumentCodec.checksum(one), DocumentCodec.checksum(generated.document()));
	}

	@Test
	void blockingTheTypeStopsTheContinentGenerator() {
		PlanDocument doc = Generation.run(input.withBlocked(List.of("plannedworld:continent")), REG, BakeOptions.defaults(2)).document();
		assertTrue(ofType(doc, "plannedworld:continent").isEmpty());
	}

	@Test
	void aGeneratorThatBreaksItsContractIsAnError() {
		FeatureGenerator bad = new FeatureGenerator() {
			@Override
			public Id id() {
				return Id.parse("test:bad");
			}

			@Override
			public int phase() {
				return 0;
			}

			@Override
			public Set<Id> produces() {
				return Set.of(Id.parse("plannedworld:hill"));
			}

			@Override
			public List<Feature> generate(io.github.sirgodless.plannedworld.api.generate.GeneratorContext c) {
				return List.of(Feature.create("x", Id.parse("plannedworld:hill"), new io.github.sirgodless.plannedworld.api.model.Geometry.PointGeom(0, 0)));
			}
		};
		Extension ext = Fixtures.extension("test:bad", r -> r.generator(bad));
		ExtensionRegistry reg = ExtensionRegistry.of(List.of(new BaseExtension(), ext));
		PlanDocument doc = DocumentText.parse("world size=4096 seed=1\nrandom on\n", 1, reg);
		IllegalStateException e = assertThrows(IllegalStateException.class, () -> Generation.run(doc, reg, BakeOptions.defaults(1)));
		assertTrue(e.getMessage().contains("origin"), e.getMessage());
	}

	@Test
	void generatorsAreCheckedAtRegistration() {
		FeatureGenerator unknown = new FeatureGenerator() {
			@Override
			public Id id() {
				return Id.parse("test:g");
			}

			@Override
			public int phase() {
				return 0;
			}

			@Override
			public Set<Id> produces() {
				return Set.of(Id.parse("test:nothing"));
			}

			@Override
			public List<Feature> generate(io.github.sirgodless.plannedworld.api.generate.GeneratorContext c) {
				return List.of();
			}
		};
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(new BaseExtension(), Fixtures.extension("test:g", r -> r.generator(unknown)))));
		assertThrows(RegistryException.class, () -> ExtensionRegistry.of(List.of(Fixtures.extension("test:a", r -> {
			r.featureType(io.github.sirgodless.plannedworld.api.model.FeatureType.builder(Id.parse("test:nothing"), io.github.sirgodless.plannedworld.api.model.FeatureType.GeometryKind.POINT).build());
			r.generator(unknown);
			r.generator(unknown);
		}))));
	}

	@Test
	void theGeneratorsRunInPhasesAndByIdWithinAPhase() {
		assertEquals(List.of("plannedworld:continents", "plannedworld:landforms", "plannedworld:hills", "plannedworld:lakes",
				"plannedworld:villages", "plannedworld:plots_tier4", "plannedworld:plots_tier4_fill"),
				REG.generators().stream().map(g -> g.id().toString()).toList());
		assertEquals(List.of(0, 1, 2, 2, 3, 4, 4), REG.generators().stream().map(FeatureGenerator::phase).toList());
	}
}
