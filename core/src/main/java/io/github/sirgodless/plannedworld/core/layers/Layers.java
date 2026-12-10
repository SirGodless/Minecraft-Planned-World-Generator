package io.github.sirgodless.plannedworld.core.layers;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.core.terrain.BiomeRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The layers of the debug views, in the order they are listed. Both values of a layer come from one
 * {@link io.github.sirgodless.plannedworld.core.terrain.Probe}: the plan value is what the plan stores, the actual value is
 * what the terrain really uses (after blending with features and with the fine noise).
 */
public final class Layers {

	/** All layers in the order the views list them. */
	public static final List<Layer> ALL;

	static {
		List<Layer> l = new ArrayList<>();
		// Fields of the plan
		l.add(new Layer("height", Ramp.TERRAIN, s -> s - 100, s -> s + 220, false, "blocks",
				(p, m) -> m == Mode.PLAN ? p.planHeight() : p.height()));
		l.add(new Layer("temperature", Ramp.HEAT, s -> 0, s -> 1, false, "",
				(p, m) -> m == Mode.PLAN ? p.planTemperature() : p.temperature()));
		l.add(new Layer("moisture", Ramp.MOISTURE, s -> 0, s -> 1, false, "",
				(p, m) -> m == Mode.PLAN ? p.planMoisture() : p.moisture()));
		l.add(new Layer("terrain_weight", Ramp.VIRIDIS, s -> 0, s -> 1, false, "",
				(p, m) -> p.planWeight()));
		l.add(new Layer("terrain_target", Ramp.TERRAIN, s -> s - 100, s -> s + 220, false, "blocks",
				(p, m) -> p.planWeight() > 0 ? p.planTarget() : Double.NaN));
		l.add(new Layer("terrain_protect", Ramp.VIRIDIS, s -> 0, s -> 1, false, "",
				(p, m) -> p.planProtect()));
		l.add(new Layer("water_level", Ramp.VIRIDIS, s -> s, s -> s + 120, false, "blocks",
				(p, m) -> m == Mode.PLAN
						? (p.planWaterLevel() == StandardFields.NO_WATER ? Double.NaN : p.planWaterLevel())
						: p.water()));
		l.add(new Layer("water_body_area", Ramp.VIRIDIS, s -> 0, s -> 10_000_000, true, "blocks²",
				(p, m) -> p.planWaterBody() > 0 ? p.planWaterBody() : Double.NaN));
		l.add(new Layer("coast_distance", Ramp.SIGNED, s -> -StandardFields.COAST_RANGE, s -> StandardFields.COAST_RANGE, false, "blocks",
				(p, m) -> p.planCoast()));
		l.add(new Layer("landform", Ramp.VIRIDIS, s -> 0, s -> 3, false, "",
				(p, m) -> p.planLandform()));
		l.add(new Layer("landform_height", Ramp.SIGNED, s -> -300, s -> 300, false, "blocks",
				(p, m) -> p.planLandformHeight()));
		l.add(blockLayer());
		// Derived by the terrain
		l.add(new Layer("slope", Ramp.VIRIDIS, s -> 0, s -> 1.5, false, "",
				(p, m) -> p.slope()));
		l.add(new Layer("detail", Ramp.SIGNED, s -> -8, s -> 8, false, "blocks",
				(p, m) -> m == Mode.PLAN ? 0 : p.detail()));
		l.add(new Layer("beach_band", Ramp.VIRIDIS, s -> 2.5, s -> 5, false, "blocks",
				(p, m) -> m == Mode.PLAN ? 3.75 : p.beachBand()));
		l.add(biomeLayer());
		l.add(ruleLayer());
		ALL = List.copyOf(l);
	}

	private Layers() {
	}

	public static Layer byId(String id) {
		for (Layer l : ALL) {
			if (l.id().equals(id)) {
				return l;
			}
		}
		return null;
	}

	public static int indexOf(String id) {
		for (int i = 0; i < ALL.size(); i++) {
			if (ALL.get(i).id().equals(id)) {
				return i;
			}
		}
		return -1;
	}

	private static Layer blockLayer() {
		int[] colors = new int[Blocks.NAMES.size()];
		java.util.Arrays.fill(colors, 0x808080);
		colors[Blocks.AIR] = 0x202020;
		colors[Blocks.STONE] = 0x8c8c8c;
		colors[Blocks.DEEPSLATE] = 0x4a4a52;
		colors[Blocks.BEDROCK] = 0x222222;
		colors[Blocks.DIRT] = 0x8b5a2b;
		colors[Blocks.GRASS_BLOCK] = 0x5ea03a;
		colors[Blocks.SAND] = 0xe3d6a1;
		colors[Blocks.GRAVEL] = 0xa8a29e;
		colors[Blocks.WATER] = 0x3566c4;
		colors[Blocks.SNOW_BLOCK] = 0xf4f8fb;
		colors[Blocks.ICE] = 0xa9c9e8;
		colors[Blocks.DIRT_PATH] = 0xb38b5b;
		colors[Blocks.COBBLESTONE] = 0x6e6e6e;
		return new Layer("surface", Blocks.NAMES, colors,
				(p, m) -> m == Mode.PLAN ? (p.planSurface() == 0 ? Double.NaN : p.planSurface()) : p.surface());
	}

	private static Layer biomeLayer() {
		List<String> names = BiomeRules.ALL;
		int[] colors = new int[names.size()];
		Map<String, PlanRaster.Surface> bySurface = PlanRaster.biomeSurfaces();
		for (int i = 0; i < colors.length; i++) {
			PlanRaster.Surface s = bySurface.get(names.get(i));
			colors[i] = s == null ? 0x808080 : s.rgb();
		}
		return new Layer("biome", names, colors, (p, m) -> {
			String b = m == Mode.PLAN ? p.planBiome() : p.biome();
			return b == null ? Double.NaN : names.indexOf(b);
		});
	}

	private static Layer ruleLayer() {
		List<String> rules = BiomeRules.RULES;
		int[] colors = {
				0xa9c9e8, 0x2a4f9c, 0x2fa6c4, 0x3566c4,
				0xe9e7d3, 0xe3d6a1,
				0xf4f8fb, 0x8c8c8c, 0xdce6ec, 0x7b8b72,
				0xb6d1c1, 0xeef3f3,
				0x5a8a63, 0x8db75c,
				0x5b7d4c, 0x35632b, 0x4f8a3a, 0x9bc96a,
				0xe0c878, 0xb7b261, 0x2f9a2f,
				0x4a80e8, 0xbfd9f0};
		return new Layer("biome_rule", rules, colors, (p, m) -> {
			String r = m == Mode.PLAN ? p.planRule() : p.rule();
			return r == null ? Double.NaN : rules.indexOf(r);
		});
	}
}
