package io.github.sirgodless.plannedworld.core.document;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.core.Fixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The wishes of a feature in the text format and the binary format (design doc, section 40.1). */
class WantsFormatTest {

	private static final String PLAN = """
			world size=4096 seed=1
			feature v1 test:village
			  at 100 100
			  want test:smith min=1 required
			  want tag:farm:grain count=3
			  want tag:trade min=1 max=2 chance=0.5
			  want test:hut min=0 max=unlimited
			  want test:market count=0
			""";

	private static PlanDocument parse(String text) {
		return DocumentText.parse(text, 1, Fixtures.testRegistry());
	}

	@Test
	void theLineIsReadWithItsShortFormsAndDefaults() {
		List<WantSpec> w = parse(PLAN).features().get(0).wants();
		assertEquals(List.of(
				WantSpec.of("test:smith", 1, 1).asRequired(),
				WantSpec.of("tag:farm:grain", 3, 3),
				WantSpec.of("tag:trade", 1, 2).withChance(0.5),
				WantSpec.of("test:hut", 0, WantSpec.UNLIMITED),
				WantSpec.of("test:market", 0, 0)), w);
	}

	@Test
	void textAndBinaryRoundTrips() {
		PlanDocument doc = parse(PLAN);
		assertEquals(doc, parse(DocumentText.export(doc)));
		assertEquals(doc, DocumentCodec.decode(DocumentCodec.encode(doc)));
		assertTrue(DocumentText.export(doc).contains("want tag:trade min=1 max=2 chance=0.5"), DocumentText.export(doc));
		assertTrue(DocumentText.export(doc).contains("want test:smith count=1 required"), DocumentText.export(doc));
		assertTrue(DocumentText.export(doc).contains("want test:hut min=0 max=unlimited"), DocumentText.export(doc));
	}

	@Test
	void aDocumentWithoutWishesKeepsItsBytes() {
		PlanDocument doc = Fixtures.sampleDocument();
		assertArrayEquals(DocumentCodec.encode(doc), DocumentCodec.encode(DocumentCodec.decode(DocumentCodec.encode(doc))));
		assertTrue(doc.features().stream().allMatch(f -> f.wants().isEmpty()));
		// the checksum changes only for documents that have wishes
		Feature f = doc.features().get(0);
		PlanDocument with = doc.withFeatures(List.of(f.withWants(List.of(WantSpec.of("test:smith", 1, 1)))));
		assertTrue(!DocumentCodec.checksum(doc).equals(DocumentCodec.checksum(with)));
	}

	@Test
	void badLinesAreRefusedWithAReason() {
		for (String bad : List.of("want", "want smith", "want tag:", "want test:smith min=2 max=1", "want test:smith count=2 min=1",
				"want test:smith chance=1.5", "want test:smith speed=3", "want test:smith count=1 count=2", "want test:smith min=x")) {
			assertThrows(DocumentTextException.class, () -> parse("world size=4096 seed=1\nfeature v test:village\n  at 0 0\n  " + bad + "\n"), bad);
		}
		assertThrows(DocumentTextException.class, () -> parse("world size=4096 seed=1\nfeature v test:village\n  at 0 0\n  want test:a count=1\n  want test:a count=2\n"));
		assertThrows(DocumentTextException.class, () -> parse("world size=4096 seed=1\nwant test:a count=1\n"));
	}

	@Test
	void theValidatorFlagsAnUnknownTypeAsATargetButNotATag() {
		PlanDocument doc = PlanDocument.empty(4096, 1).withFeatures(List.of(
				Feature.create("v", Id.parse("test:village"), new Geometry.PointGeom(0, 0))
						.withWants(List.of(WantSpec.of("test:nothing", 1, 1), WantSpec.of("tag:anything", 1, 1)))));
		List<Message> ms = DocumentValidator.validate(doc, Fixtures.testRegistry());
		assertTrue(ms.stream().anyMatch(m -> m.severity() == Message.Severity.ERROR && m.text().key().equals("validation.unknown_want_target")), ms.toString());
		assertEquals(1, ms.stream().filter(m -> m.text().key().equals("validation.unknown_want_target")).count());
	}
}
