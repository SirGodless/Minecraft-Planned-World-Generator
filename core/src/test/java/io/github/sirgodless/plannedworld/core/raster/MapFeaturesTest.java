package io.github.sirgodless.plannedworld.core.raster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MapFeaturesTest {

	private static final String PLAN = """
			world size=8192 seed=7

			feature lake1 plannedworld:lake
			  param radius=45
			  at 150 150

			feature v1 plannedworld:village
			  param radius=90
			  at 300 150
			  condition plannedworld:near_water max_distance=200

			feature v1/market_plot plannedworld:market_plot in=v1
			  circle 300 150 r=9

			feature v1/market plannedworld:market in=v1/market_plot
			  at 0 0

			feature v1/smith_plot plannedworld:smith_plot in=v1
			  circle 335 190 r=6

			feature v1/smithy plannedworld:smith in=v1/smith_plot
			  at 0 0

			feature v2 plannedworld:village generated=example
			  param radius=70
			  at -900 700
			  condition plannedworld:near_water max_distance=60

			feature v2/smith_plot plannedworld:smith_plot in=v2 generated=example
			  circle -880 720 r=6

			feature v2/smithy plannedworld:smith in=v2/smith_plot generated=example
			  at 0 0
			""";

	private static final ExtensionRegistry REG = ExtensionRegistry.of(List.of(new BaseExtension()));
	private static List<MapFeature> features;

	@BeforeAll
	static void run() {
		PlanDocument doc = DocumentText.parse(PLAN, 1, REG);
		PlanResult r = PlanRunner.run(doc, REG, 2);
		features = MapFeatures.of(r.resolved(), r.messages());
	}

	private static Map<String, MapFeature> byId() {
		return features.stream().collect(Collectors.toMap(MapFeature::id, f -> f));
	}

	@Test
	void everyResolvedFeatureIsThereWithItsState() {
		Map<String, MapFeature> m = byId();
		assertEquals(MapFeature.Status.ACTIVE, m.get("lake1").status());
		assertEquals(MapFeature.ShapeKind.POINT, m.get("lake1").shapeKind());
		assertEquals(150f, m.get("lake1").shape()[0]);
		assertTrue(m.get("lake1").boundsContain(150, 150));
		// v2 is too far from water
		assertEquals(MapFeature.Status.NOT_GENERATED, m.get("v2").status());
		assertTrue(m.get("v2").generated());
		assertEquals("v1/smith_plot", m.get("v1/smithy").parentId());
		assertTrue(m.get("v1/smith_plot").plot());
		assertFalse(m.get("v1/smithy").plot());
		assertEquals("", m.get("v1").parentId());
	}

	@Test
	void aRoundTripKeepsEverythingAndBatchesStayWithinTheLimit() {
		for (int limit : new int[] {1, 200, 100_000}) {
			List<byte[]> blocks = MapFeatures.encode(features, limit);
			List<MapFeature> back = new ArrayList<>();
			for (byte[] b : blocks) {
				back.addAll(MapFeatures.decode(b));
				if (limit > 1 && MapFeatures.decode(b).size() > 1) {
					assertTrue(b.length <= limit, "block " + b.length + " over the limit " + limit);
				}
			}
			assertEquals(features, back, "limit " + limit);
			if (limit == 1) {
				assertEquals(features.size(), blocks.size());
			}
		}
	}

	@Test
	void polygonsAndPlotsSurviveTheRoundTrip() {
		MapFeature poly = new MapFeature("p", "x:y", "", MapFeature.Status.WARNING, true, true, 0.5f, 0, 0, 10, 10,
				MapFeature.ShapeKind.POLYGON, new float[] {0, 0, 10, 0, 10, 10, 0, 10}, List.of("a.b 1", "c.d"));
		List<MapFeature> back = MapFeatures.decode(MapFeatures.encode(List.of(poly), 1000).get(0));
		assertEquals(List.of(poly), back);
		assertEquals(4, back.get(0).shapePoints());
	}

	@Test
	void damagedBlocksAreRejected() {
		byte[] good = MapFeatures.encode(features, 100_000).get(0);
		assertThrows(IllegalArgumentException.class, () -> MapFeatures.decode(java.util.Arrays.copyOf(good, good.length - 3)));
		assertThrows(IllegalArgumentException.class, () -> MapFeatures.decode(new byte[] {0, 0, 0}));
		byte[] extra = java.util.Arrays.copyOf(good, good.length + 1);
		assertThrows(IllegalArgumentException.class, () -> MapFeatures.decode(extra));
	}

	@Test
	void anEmptyListGivesNoBlocks() {
		assertTrue(MapFeatures.encode(List.of(), 1000).isEmpty());
	}
}
