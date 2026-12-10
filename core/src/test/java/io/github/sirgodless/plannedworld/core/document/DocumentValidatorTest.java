package io.github.sirgodless.plannedworld.core.document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.core.Fixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentValidatorTest {

	private static List<Message> validate(Feature... features) {
		return DocumentValidator.validate(PlanDocument.empty(16384, 1).withFeatures(List.of(features)), Fixtures.testRegistry());
	}

	private static boolean has(List<Message> ms, Message.Severity sev, String key) {
		return ms.stream().anyMatch(m -> m.severity() == sev && m.text().key().equals(key));
	}

	@Test
	void sampleDocumentIsValid() {
		List<Message> ms = DocumentValidator.validate(Fixtures.sampleDocument(), Fixtures.testRegistry());
		assertFalse(DocumentValidator.hasErrors(ms), ms.toString());
	}

	@Test
	void unknownTypeIsAnError() {
		List<Message> ms = validate(Feature.create("x", Id.parse("nope:thing"), new Geometry.PointGeom(0, 0)));
		assertTrue(has(ms, Message.Severity.ERROR, "validation.unknown_type"));
	}

	@Test
	void paramsAreCheckedAgainstTheHardLimits() {
		assertTrue(has(validate(Fixtures.villageAt("v", 0, 0, 5000)), Message.Severity.ERROR, "validation.param_out_of_range"));
		assertTrue(has(validate(Fixtures.villageAt("v", 0, 0, 0)), Message.Severity.ERROR, "validation.param_out_of_range"));
		assertTrue(has(validate(Fixtures.villageAt("v", 0, 0, 5).withParam("size", new ParamValue.Text("x"))), Message.Severity.ERROR, "validation.param_kind"));
		assertTrue(has(validate(Fixtures.villageAt("v", 0, 0, 5).withParam("style", new ParamValue.Choice("gold"))), Message.Severity.ERROR, "validation.param_choice"));
		assertTrue(has(validate(Fixtures.villageAt("v", 0, 0, 5).withParam("mystery", new ParamValue.Int(1))), Message.Severity.WARNING, "validation.unknown_param"));
		assertFalse(DocumentValidator.hasErrors(validate(Fixtures.villageAt("v", 0, 0, 1000))));
	}

	@Test
	void boundTypeNeedsAParent() {
		assertTrue(has(validate(Fixtures.smithAt("s", 0, 0)), Message.Severity.ERROR, "validation.bound_without_parent"));
	}

	@Test
	void partsMustFitTheirParent() {
		Feature river = Fixtures.riverFeature("r").withChildren(List.of(Fixtures.smithAt("s", 0, 0)));
		assertTrue(has(validate(river), Message.Severity.ERROR, "validation.not_attachable"));
	}

	@Test
	void maxPerParentIsEnforced() {
		Feature v = Fixtures.villageAt("v", 0, 0, 5).withChildren(List.of(Fixtures.smithAt("s1", 0, 0), Fixtures.smithAt("s2", 5, 5)));
		List<Message> ms = validate(v);
		assertEquals(1, ms.stream().filter(m -> m.text().key().equals("validation.too_many_parts")).count());
	}

	@Test
	void duplicateIdsAcrossTheTreeAreAnError() {
		Feature v = Fixtures.villageAt("same", 0, 0, 5).withChildren(List.of(Fixtures.smithAt("same", 0, 0)));
		assertTrue(has(validate(v), Message.Severity.ERROR, "validation.duplicate_id"));
	}

	@Test
	void wrongGeometryKindIsAnError() {
		Feature bad = Feature.create("r", Fixtures.RIVER, new Geometry.PointGeom(0, 0));
		assertTrue(has(validate(bad), Message.Severity.ERROR, "validation.geometry_kind"));
	}

	@Test
	void blockedTypesStayAsDataWithAWarning() {
		PlanDocument doc = PlanDocument.empty(16384, 1).withBlocked(List.of("test:river", "test:*"))
				.withFeatures(List.of(Fixtures.riverFeature("r"), Fixtures.villageAt("v", 0, 0, 5)));
		List<Message> ms = DocumentValidator.validate(doc, Fixtures.testRegistry());
		assertEquals(2, ms.stream().filter(m -> m.text().key().equals("validation.blocked_type")).count());
		assertFalse(DocumentValidator.hasErrors(ms));
	}

	@Test
	void danglingRelationsAreWarnings() {
		Feature r = Fixtures.riverFeature("r").withRelations(List.of(new Feature.Relation("mouth", "ghost")));
		assertTrue(has(validate(r), Message.Severity.WARNING, "validation.relation_target_missing"));
	}

	@Test
	void messagesNameTheExtensionTheyComeFrom() {
		List<Message> ms = validate(Fixtures.villageAt("v", 0, 0, 5000));
		assertTrue(ms.stream().allMatch(m -> m.source().equals("test:world")), ms.toString());
	}

	@Test
	void messagesAreInStableOrder() {
		Feature a = Fixtures.villageAt("a", 0, 0, 5000);
		Feature b = Fixtures.villageAt("b", 0, 0, 5000);
		assertEquals(validate(a, b), validate(b, a));
	}
}
