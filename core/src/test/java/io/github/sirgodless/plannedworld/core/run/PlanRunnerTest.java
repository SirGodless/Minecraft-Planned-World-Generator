package io.github.sirgodless.plannedworld.core.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.Fixtures;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.PlanValidationException;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.registry.MissingExtensionException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlanRunnerTest {

	private static ExtensionRegistry registry(Extension... more) {
		List<Extension> all = new ArrayList<>(List.of(new BaseExtension(), Fixtures.extension("test:world", Fixtures.village(), Fixtures.smith(), Fixtures.river())));
		all.addAll(List.of(more));
		return ExtensionRegistry.of(all);
	}

	private static PlanDocument emptyWorld(long size, long seed) {
		return PlanDocument.empty(size, seed);
	}

	@Test
	void aWorldWithoutFeaturesWorks() {
		PlanResult r = PlanRunner.run(emptyWorld(4096, 1), registry(), 1);
		assertEquals(List.of("plannedworld:continents", "plannedworld:landforms", "plannedworld:base_fields", "plannedworld:climate", "plannedworld:shape", "plannedworld:water_bodies",
				"plannedworld:resolve", "plannedworld:plots"), r.stageOrder().stream().map(Id::toString).toList());
		double h = r.fields().get(BaseExtension.HEIGHT).sample(0, 0);
		assertTrue(h >= 40 && h <= 120, "Height " + h);
		double m = r.fields().get(BaseExtension.MOISTURE).sample(0, 0);
		assertTrue(m >= 0 && m <= 1, "Moisture " + m);
		assertTrue(r.messages().isEmpty());
	}

	@Test
	void sameDocumentGivesIdenticalFields() {
		PlanResult a = PlanRunner.run(emptyWorld(8192, 42), registry(), 1);
		PlanResult b = PlanRunner.run(emptyWorld(8192, 42), registry(), 1);
		assertEquals(a.fieldsChecksum(), b.fieldsChecksum());
		assertNotEquals(a.fieldsChecksum(), PlanRunner.run(emptyWorld(8192, 43), registry(), 1).fieldsChecksum());
	}

	@Test
	void threadCountDoesNotChangeTheResult() {
		String reference = PlanRunner.run(emptyWorld(16384, 7), registry(), 1).fieldsChecksum();
		for (int threads : new int[] {2, 3, 8}) {
			assertEquals(reference, PlanRunner.run(emptyWorld(16384, 7), registry(), threads).fieldsChecksum(), "Threads: " + threads);
		}
	}

	@Test
	void referenceWorldChecksumStaysFixed() {
		// If this value changes, the base landscape has changed (raise the extension version).
		PlanResult r = PlanRunner.run(emptyWorld(4096, 12345), registry(), 4);
		assertEquals("200aab7810d2885b2aba09ff321eeed65e896fa53787f18bc59bca2399d12d00", r.fieldsChecksum());
		// The fields of milestone 3 are bit-identical: milestone 4 only added the field of the water bodies
		assertEquals("8d54dbe48b5e71ba16911f8acacbbc9368d4f653972ca1233de760553e046d91", r.fieldsChecksumExcept(StandardFields.WATER_BODY_AREA, StandardFields.LANDFORM, StandardFields.LANDFORM_HEIGHT));
	}

	@Test
	void documentWithErrorsIsRefused() {
		PlanDocument doc = emptyWorld(4096, 1).withFeatures(List.of(Fixtures.villageAt("v", 0, 0, 99999)));
		PlanValidationException e = assertThrows(PlanValidationException.class, () -> PlanRunner.run(doc, registry(), 1));
		assertTrue(e.messages().stream().anyMatch(m -> m.severity() == Message.Severity.ERROR));
	}

	@Test
	void missingExtensionStopsTheRun() {
		PlanDocument doc = emptyWorld(4096, 1).withExtensions(List.of(new PlanDocument.ExtensionRef(Id.parse("volcano:core"), "1")));
		MissingExtensionException e = assertThrows(MissingExtensionException.class, () -> PlanRunner.run(doc, registry(), 1));
		assertEquals("volcano:core", e.extension());
	}

	private static Stage probe(String id, Id read, Id write, List<String> log) {
		return new Stage() {
			@Override
			public Id id() {
				return Id.parse(id);
			}

			@Override
			public Set<Id> readsFields() {
				return read == null ? Set.of() : Set.of(read);
			}

			@Override
			public Set<Id> writesFields() {
				return write == null ? Set.of() : Set.of(write);
			}

			@Override
			public void run(StageContext ctx) {
				log.add(id);
				if (write != null) {
					ctx.field(write).fill((x, z) -> 1);
				}
			}
		};
	}

	@Test
	void stagesRunInDependencyOrderAndOnlyTouchDeclaredFields() {
		List<String> log = new ArrayList<>();
		Id extra = Id.parse("test:extra");
		Extension ext = Fixtures.extension("test:more", r -> {
			r.field(new FieldDef(extra, 16, 0));
			r.stage(probe("test:b_reader", extra, null, log));
			r.stage(probe("test:a_writer", null, extra, log));
		});
		PlanRunner.run(emptyWorld(2048, 1), registry(ext), 1);
		assertTrue(log.indexOf("test:a_writer") < log.indexOf("test:b_reader"), log.toString());

		Extension cheater = Fixtures.extension("test:cheat", r -> r.stage(new Stage() {
			@Override
			public Id id() {
				return Id.parse("test:cheat");
			}

			@Override
			public void run(StageContext ctx) {
				ctx.field(BaseExtension.HEIGHT);
			}
		}));
		assertThrows(IllegalStateException.class, () -> PlanRunner.run(emptyWorld(2048, 1), registry(cheater), 1));
	}

	@Test
	void featureRandomIsIndependentOfOtherFeatures() {
		java.util.Map<String, Long> seen = new java.util.TreeMap<>();
		Extension ext = Fixtures.extension("test:rng", r -> r.stage(new Stage() {
			@Override
			public Id id() {
				return Id.parse("test:rng");
			}

			@Override
			public void run(StageContext ctx) {
				for (var p : ctx.features().all()) {
					seen.put(p.feature().id(), ctx.randomFor(p.feature().id()).nextLong());
				}
			}
		}));
		PlanRunner.run(emptyWorld(8192, 5).withFeatures(List.of(Fixtures.villageAt("a", 0, 0, 5))), registry(ext), 1);
		long alone = seen.get("a");
		seen.clear();
		PlanRunner.run(emptyWorld(8192, 5).withFeatures(List.of(Fixtures.villageAt("a", 0, 0, 5), Fixtures.villageAt("b", 100, 0, 5), Fixtures.riverFeature("c"))), registry(ext), 1);
		assertEquals(alone, seen.get("a"));
		assertEquals(3, seen.size());
	}

	@Test
	void documentWithFeaturesRunsAndIsStable() {
		PlanDocument doc = Fixtures.sampleDocument().withExtensions(List.of());
		String a = PlanRunner.run(doc, registry(), 2).fieldsChecksum();
		assertEquals(a, PlanRunner.run(DocumentCodec.decode(DocumentCodec.encode(doc)), registry(), 3).fieldsChecksum());
	}
}
