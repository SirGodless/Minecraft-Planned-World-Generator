package io.github.sirgodless.plannedworld.core.document;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.RawField;
import io.github.sirgodless.plannedworld.core.Fixtures;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentCodecTest {

	@Test
	void roundTripKeepsEverything() {
		PlanDocument doc = Fixtures.sampleDocument();
		PlanDocument back = DocumentCodec.decode(DocumentCodec.encode(doc));
		assertEquals(doc, back);
	}

	@Test
	void encodingIsCanonical() {
		byte[] a = DocumentCodec.encode(Fixtures.sampleDocument());
		byte[] b = DocumentCodec.encode(DocumentCodec.decode(a));
		assertArrayEquals(a, b);
	}

	@Test
	void orderOfFeaturesInTheInputDoesNotMatter() {
		PlanDocument doc = Fixtures.sampleDocument();
		List<Feature> reversed = new ArrayList<>(doc.features());
		java.util.Collections.reverse(reversed);
		assertArrayEquals(DocumentCodec.encode(doc), DocumentCodec.encode(doc.withFeatures(reversed)));
	}

	@Test
	void everyValueKindSurvives() {
		Feature f = Feature.create("f", Id.parse("test:river"), new Geometry.PointGeom(1.5, -2.5))
				.withParam("num", new ParamValue.Num(-0.0))
				.withParam("int", new ParamValue.Int(Long.MIN_VALUE))
				.withParam("int2", new ParamValue.Int(Long.MAX_VALUE))
				.withParam("bool", new ParamValue.Bool(true))
				.withParam("text", new ParamValue.Text("Exercise äöü 中"))
				.withParam("choice", new ParamValue.Choice("a"))
				.withParam("vec", new ParamValue.Vec(List.of(1.0, 2.0, 3.0)))
				.withParam("ref", new ParamValue.Ref("other"))
				.withAttributes(java.util.Map.of("pop", new ParamValue.Int(7)))
				.withGeometry(new Geometry.Polygon(List.of(new Geometry.PointGeom(0, 0), new Geometry.PointGeom(1, 0), new Geometry.PointGeom(0, 1))));
		PlanDocument doc = PlanDocument.empty(1000, -5).withFeatures(List.of(f));
		assertEquals(doc, DocumentCodec.decode(DocumentCodec.encode(doc)));
	}

	@Test
	void unknownFieldsArePreservedAtDocumentAndFeatureLevel() {
		PlanDocument doc = Fixtures.sampleDocument();
		RawField docExtra = new RawField(99, new byte[] {1, 2, 3});
		RawField featureExtra = new RawField(77, new byte[] {9, 8});
		Feature f = doc.features().get(0).withUnknown(List.of(featureExtra));
		List<Feature> features = new ArrayList<>(doc.features());
		features.set(0, f);
		PlanDocument withExtra = doc.withFeatures(features).withUnknown(List.of(docExtra));
		byte[] bytes = DocumentCodec.encode(withExtra);
		PlanDocument back = DocumentCodec.decode(bytes);
		assertEquals(List.of(docExtra), back.unknown());
		assertEquals(List.of(featureExtra), back.features().get(0).unknown());
		assertArrayEquals(bytes, DocumentCodec.encode(back));
	}

	@Test
	void checksumDependsOnContent() {
		PlanDocument doc = Fixtures.sampleDocument();
		String a = DocumentCodec.checksum(doc);
		assertEquals(a, DocumentCodec.checksum(DocumentCodec.decode(DocumentCodec.encode(doc))));
		assertNotEquals(a, DocumentCodec.checksum(PlanDocument.empty(doc.worldSize(), doc.seed() + 1).withFeatures(doc.features())));
	}

	@Test
	void referenceChecksumStaysFixed() {
		// If this value changes, the format or the canonicalization has changed (raise the format version).
		assertEquals("f7d77b542f8dc186c8d825593ac29dffffa322dd4500c3974cf935f18d3abf63", DocumentCodec.checksum(Fixtures.sampleDocument()));
	}

	@Test
	void rejectsBrokenInput() {
		byte[] good = DocumentCodec.encode(Fixtures.sampleDocument());
		assertThrows(DocumentFormatException.class, () -> DocumentCodec.decode(new byte[0]));
		byte[] badMagic = good.clone();
		badMagic[0] = 'X';
		assertThrows(DocumentFormatException.class, () -> DocumentCodec.decode(badMagic));
		byte[] newerVersion = Arrays.copyOf(good, good.length - 4);
		newerVersion[5] = 2;
		byte[] newerWithCrc = DocumentCodec.withTrailer(newerVersion);
		assertThrows(DocumentFormatException.class, () -> DocumentCodec.decode(newerWithCrc));
				for (int cut = 7; cut < good.length; cut += 1) {
			byte[] truncated = Arrays.copyOf(good, cut);
			assertThrows(DocumentFormatException.class, () -> DocumentCodec.decode(truncated));
		}
	}

	@Test
	void bitFlipsAreCaughtByTheChecksum() {
		byte[] good = DocumentCodec.encode(Fixtures.sampleDocument());
		java.util.Random rnd = new java.util.Random(7);
		for (int i = 0; i < 500; i++) {
			byte[] bad = good.clone();
			bad[rnd.nextInt(bad.length)] ^= (byte) (1 << rnd.nextInt(8));
			assertThrows(DocumentFormatException.class, () -> DocumentCodec.decode(bad));
		}
	}

	@Test
	void randomBytesBehindAValidChecksumNeverCrashTheParser() {
		byte[] good = DocumentCodec.encode(Fixtures.sampleDocument());
		byte[] body = Arrays.copyOf(good, good.length - 4);
		java.util.Random rnd = new java.util.Random(11);
		for (int i = 0; i < 5000; i++) {
			byte[] bad = body.clone();
			int flips = 1 + rnd.nextInt(3);
			for (int k = 0; k < flips; k++) {
				bad[6 + rnd.nextInt(bad.length - 6)] ^= (byte) (1 << rnd.nextInt(8));
			}
			try {
				DocumentCodec.decode(DocumentCodec.withTrailer(bad));
			} catch (DocumentFormatException expected) {
				// allowed: a clean error. Any other exception fails the test.
			}
		}
	}

	@Test
	void tooDeepNestingIsRejectedOnRead() {
		Feature leaf = Feature.create("n" + 20, Fixtures.VILLAGE, new Geometry.PointGeom(0, 0));
		for (int i = 19; i >= 0; i--) {
			leaf = Feature.create("n" + i, Fixtures.VILLAGE, new Geometry.PointGeom(0, 0)).withChildren(List.of(leaf));
		}
		byte[] bytes = DocumentCodec.encode(PlanDocument.empty(1000, 1).withFeatures(List.of(leaf)));
		assertThrows(DocumentFormatException.class, () -> DocumentCodec.decode(bytes));
	}
}
