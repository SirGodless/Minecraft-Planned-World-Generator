package io.github.sirgodless.plannedworld.core.layers;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import io.github.sirgodless.plannedworld.core.terrain.BiomeRules;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import io.github.sirgodless.plannedworld.core.terrain.FieldSource;
import io.github.sirgodless.plannedworld.core.terrain.Probe;
import io.github.sirgodless.plannedworld.core.terrain.TerrainSampler;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LayersTest {

	private static final long SEED = 20260101L;
	private static final PlanDocument DOC = PlanDocument.empty(8192, SEED);
	private static TerrainSampler sampler;
	private static int sea;

	@BeforeAll
	static void bake() {
		PlanResult r = PlanRunner.run(DOC, ExtensionRegistry.of(List.of(new BaseExtension())), 2);
		sampler = new TerrainSampler(FieldSource.of(r.fields()), SEED, DOC.dimensions());
		sea = sampler.seaLevel();
	}

	@Test
	void layerIdsAreUniqueAndFound() {
		Set<String> ids = new HashSet<>();
		for (Layer l : Layers.ALL) {
			assertTrue(ids.add(l.id()), l.id());
			assertEquals(l, Layers.byId(l.id()));
			assertEquals(Layers.ALL.indexOf(l), Layers.indexOf(l.id()));
		}
		assertEquals(null, Layers.byId("nothing"));
		assertEquals(-1, Layers.indexOf("nothing"));
		assertTrue(Layers.ALL.size() >= 10);
	}

	@Test
	void theProbeAgreesWithTheColumn() {
		for (int z = -3000; z < 3000; z += 437) {
			for (int x = -3500; x < 3500; x += 389) {
				Column c = sampler.column(x, z);
				Probe p = sampler.probe(x, z);
				assertEquals(c.top(), p.top(), x + "," + z);
				assertEquals(c.water(), p.water());
				assertEquals(c.surface(), p.surface());
				assertEquals(c.filler(), p.filler());
				assertEquals(c.biome(), p.biome());
				assertTrue(BiomeRules.RULES.contains(p.rule()), p.rule());
				assertTrue(BiomeRules.ALL.contains(p.planBiome()), p.planBiome());
				assertTrue(BiomeRules.RULES.contains(p.planRule()), p.planRule());
			}
		}
	}

	@Test
	void everyRuleBelongsToItsBiome() {
		// The rule decides the biome: the same input must give the same rule and biome
		for (double t = 0; t <= 1; t += 0.05) {
			for (double m = 0; m <= 1; m += 0.05) {
				for (double depth : new double[] {-40, -10, 1, 20, 55, 80}) {
					BiomeRules.Decision d = BiomeRules.decide(depth, 3, 0.1, t, m);
					assertEquals(d.biome(), BiomeRules.choose(depth, 3, 0.1, t, m));
					assertTrue(d.ruleId() >= 0, d.rule());
				}
			}
		}
	}

	@Test
	void planAndActualDifferWhereNoiseActs() {
		Layer temperature = Layers.byId("temperature");
		Layer detail = Layers.byId("detail");
		Layer weight = Layers.byId("terrain_weight");
		int different = 0;
		int n = 0;
		for (int z = -2000; z < 2000; z += 211) {
			for (int x = -2000; x < 2000; x += 197) {
				Probe p = sampler.probe(x, z);
				n++;
				if (temperature.value(p, Mode.PLAN) != temperature.value(p, Mode.ACTUAL)) {
					different++;
				}
				assertEquals(0, detail.value(p, Mode.PLAN), 0);
				assertTrue(Math.abs(detail.value(p, Mode.ACTUAL)) <= 20);
				assertEquals(weight.value(p, Mode.PLAN), weight.value(p, Mode.ACTUAL), 0, "used as stored");
				// The noise on the temperature is at most 0.07
				assertEquals(temperature.value(p, Mode.PLAN), temperature.value(p, Mode.ACTUAL), 0.0701);
			}
		}
		assertTrue(different > n / 2, "the noise changes the temperature nearly everywhere: " + different + " of " + n);
	}

	@Test
	void quantizingKeepsValuesAndNone() {
		for (Layer l : Layers.ALL) {
			assertEquals(LayerRaster.NONE, LayerRaster.quantize(l, sea, Double.NaN), l.id());
			assertTrue(Double.isNaN(LayerRaster.dequantize(l, sea, LayerRaster.NONE)));
			if (l.categorical()) {
				for (int id = 0; id < l.categories().size(); id++) {
					assertEquals(id, LayerRaster.dequantize(l, sea, LayerRaster.quantize(l, sea, id)), 0);
					assertNotNull(l.categoryName(id));
					assertTrue(l.rgb(id, sea) >= 0);
				}
			} else {
				double lo = l.min(sea);
				double hi = l.max(sea);
				for (int i = 0; i <= 10; i++) {
					double v = lo + (hi - lo) * i / 10.0;
					if (l.id().equals("water_body_area")) {
						v = Math.pow(10, Math.log10(1 + hi) * i / 10.0) - 1;
					}
					double back = LayerRaster.dequantize(l, sea, LayerRaster.quantize(l, sea, v));
					double tolerance = l.id().equals("water_body_area") ? Math.max(1, v * 0.001) : (hi - lo) / 60000.0;
					assertEquals(v, back, tolerance, l.id() + " " + v);
				}
				assertEquals(LayerRaster.quantize(l, sea, hi), LayerRaster.quantize(l, sea, hi + 1000), "above the range is clamped");
			}
		}
	}

	@Test
	void rampsRunFromFirstToLastColor() {
		for (Ramp r : Ramp.values()) {
			assertEquals(r.rgb(0), r.rgb(-5));
			assertEquals(r.rgb(1), r.rgb(5));
			assertEquals(r.rgb(0), r.rgb(Double.NaN));
			assertTrue(r.rgb(0.5) != r.rgb(0) || r == Ramp.SIGNED);
		}
		// Hot is red, cold is blue
		assertTrue((Ramp.HEAT.rgb(1) >> 16) > (Ramp.HEAT.rgb(1) & 0xFF));
		assertTrue((Ramp.HEAT.rgb(0) & 0xFF) > (Ramp.HEAT.rgb(0) >> 16));
	}

	@Test
	void tilesAreDeterministicAndEmptyOutsideTheWorld() {
		Layer l = Layers.byId("temperature");
		short[] a = LayerRaster.render(sampler, DOC.worldSize(), l, Mode.ACTUAL, 2, -1, -1);
		short[] b = LayerRaster.render(sampler, DOC.worldSize(), l, Mode.ACTUAL, 2, -1, -1);
		assertArrayEquals(a, b);
		short[] plan = LayerRaster.render(sampler, DOC.worldSize(), l, Mode.PLAN, 2, -1, -1);
		assertTrue(!java.util.Arrays.equals(a, plan), "plan and actual differ");
		int step = PlanRaster.step(5);
		int tx = (int) (DOC.worldSize() / 2 / (PlanRaster.TILE * (long) step));
		for (short s : LayerRaster.render(sampler, DOC.worldSize(), l, Mode.ACTUAL, 5, tx, 0)) {
			assertEquals(LayerRaster.NONE, s & 0xFFFF);
		}
		assertThrows(IllegalArgumentException.class, () -> LayerRaster.render(sampler, DOC.worldSize(), l, Mode.ACTUAL, 8, 0, 0));
	}

	@Test
	void aTilePixelEqualsTheProbeAtItsCenter() {
		Layer l = Layers.byId("height");
		short[] t = LayerRaster.render(sampler, DOC.worldSize(), l, Mode.ACTUAL, 0, 0, 0);
		for (int z = 0; z < 128; z += 17) {
			for (int x = 0; x < 128; x += 13) {
				Probe p = sampler.probe(x, z);
				assertEquals(LayerRaster.quantize(l, sea, l.value(p, Mode.ACTUAL)), t[z * 128 + x] & 0xFFFF);
			}
		}
	}

	@Test
	void theSurroundingsHaveTheCenterInTheMiddle() {
		Layer l = Layers.byId("moisture");
		LayerRaster.Around a = LayerRaster.around(sampler, DOC.worldSize(), l, 100, -200, 33, 8);
		int mid = 16 * 33 + 16;
		Probe p = sampler.probe(100, -200);
		assertEquals((float) l.value(p, Mode.PLAN), a.plan()[mid], 0);
		assertEquals((float) l.value(p, Mode.ACTUAL), a.actual()[mid], 0);
		assertEquals(Layers.ALL.size(), a.centerPlan().length);
		assertEquals(Layers.byId("temperature").value(p, Mode.ACTUAL), a.centerActual()[Layers.indexOf("temperature")], 0);
		assertThrows(IllegalArgumentException.class, () -> LayerRaster.around(sampler, DOC.worldSize(), l, 0, 0, 32, 8));
		// Outside the world nothing is there
		LayerRaster.Around edge = LayerRaster.around(sampler, DOC.worldSize(), l, (int) (DOC.worldSize() / 2) - 8, 0, 5, 8);
		assertTrue(Float.isNaN(edge.plan()[2 * 5 + 4]), "the east side of the grid lies outside");
		assertTrue(!Float.isNaN(edge.plan()[2 * 5 + 2]));
	}

	@Test
	void referenceLayerTilesStayFixed() throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-256");
		for (Layer l : Layers.ALL) {
			for (Mode m : Mode.values()) {
				for (short s : LayerRaster.render(sampler, DOC.worldSize(), l, m, 2, -1, 0)) {
					md.update((byte) (s >> 8));
					md.update((byte) s);
				}
			}
		}
		assertEquals("0fcc2412f27a72141353d0d845b5af0c7b7aa230faf770f4ef282b3ba2ca075b", HexFormat.of().formatHex(md.digest()));
	}
}
