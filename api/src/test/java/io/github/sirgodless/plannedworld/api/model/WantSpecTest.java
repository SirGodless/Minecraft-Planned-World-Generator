package io.github.sirgodless.plannedworld.api.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import java.util.List;
import org.junit.jupiter.api.Test;

class WantSpecTest {

	private static FeatureType type(String id, String tag, String category) {
		return FeatureType.builder(Id.parse(id), FeatureType.GeometryKind.POINT).tags(tag).category(category).build();
	}

	@Test
	void aTargetIsATypeATagOrACategory() {
		FeatureType market = type("test:market", "trade", "settlement");
		assertTrue(WantSpec.of("test:market", 0, 1).matches(market));
		assertTrue(WantSpec.of("tag:trade", 0, 1).matches(market));
		assertTrue(WantSpec.of("category:settlement", 0, 1).matches(market));
		assertFalse(WantSpec.of("test:smith", 0, 1).matches(market));
		assertFalse(WantSpec.of("tag:craft", 0, 1).matches(market));
		assertFalse(WantSpec.of("category:transport", 0, 1).matches(market));
	}

	@Test
	void theWishesOfAFeatureReplaceTheWishesOfItsTypeWithTheSameTargetAndTheRestStays() {
		List<WantSpec> defaults = List.of(WantSpec.of("test:market", 0, 1), WantSpec.of("test:farm", 2, 5), WantSpec.of("test:smith", 0, 1));
		List<WantSpec> mine = List.of(WantSpec.of("test:farm", 8, 8));
		List<WantSpec> effective = WantSpec.effective(defaults, mine);
		assertEquals(3, effective.size());
		assertTrue(effective.contains(WantSpec.of("test:market", 0, 1)));
		assertTrue(effective.contains(WantSpec.of("test:smith", 0, 1)));
		assertTrue(effective.contains(WantSpec.of("test:farm", 8, 8)));
		assertFalse(effective.contains(WantSpec.of("test:farm", 2, 5)));
	}

	@Test
	void aFeatureWithoutWishesHasThoseOfItsType() {
		FeatureType village = FeatureType.builder(Id.parse("test:village"), FeatureType.GeometryKind.POINT)
				.want(WantSpec.of("test:market", 0, 1)).build();
		Feature f = Feature.create("v", village.id(), new Geometry.PointGeom(0, 0));
		assertEquals(List.of(WantSpec.of("test:market", 0, 1)), village.wantsOf(f));
		assertEquals(List.of(WantSpec.of("test:market", 2, 2)), village.wantsOf(f.withWants(List.of(WantSpec.of("test:market", 2, 2)))));
	}

	@Test
	void invalidWishesAreRefused() {
		assertThrows(IllegalArgumentException.class, () -> WantSpec.of("test:a", -1, 1));
		assertThrows(IllegalArgumentException.class, () -> WantSpec.of("test:a", 3, 2));
		assertThrows(IllegalArgumentException.class, () -> WantSpec.of("test:a", 0, 1).withChance(1.5));
		assertThrows(IllegalArgumentException.class, () -> WantSpec.of(" ", 0, 1));
	}
}
