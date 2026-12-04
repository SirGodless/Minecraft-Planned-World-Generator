package io.github.sirgodless.plannedworld.core.raster;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import io.github.sirgodless.plannedworld.core.terrain.TerrainSampler;
import java.util.HashMap;
import java.util.Map;

/**
 * Top-down map of the plan as square tiles, computed from the terrain sampler alone: no chunk has to exist, so the
 * whole world can be shown before anybody explored it. Pure and deterministic (design doc, section 32).
 *
 * <p>A tile has {@link #TILE} x {@link #TILE} pixels. At zoom {@code level} a pixel covers {@code 2^level} x {@code 2^level}
 * blocks and tile {@code (tx, tz)} starts at block {@code (tx * TILE * 2^level, tz * TILE * 2^level)}. Per pixel there are
 * two bytes: the {@link Surface} and a shade (relief for land, depth for water). The color is {@link #rgb}.
 */
public final class PlanRaster {

	public static final int TILE = 128;
	/** Highest zoom level: 128 blocks per pixel, a tile covers 16384 blocks. */
	public static final int MAX_LEVEL = 7;

	/** What a pixel shows. The ordinal is the byte in the tile. {@code rgb}: base color before the shade. */
	public enum Surface {
		UNKNOWN(0x1b1b1f),
		DEEP_OCEAN(0x2a4f9c), OCEAN(0x3566c4), WARM_OCEAN(0x2fa6c4), FROZEN_OCEAN(0xa9c9e8),
		RIVER(0x4a80e8), FROZEN_RIVER(0xbfd9f0),
		BEACH(0xe3d6a1), SNOWY_BEACH(0xe9e7d3),
		PLAINS(0x8db75c), FOREST(0x4f8a3a), DARK_FOREST(0x35632b), SWAMP(0x5b7d4c),
		TAIGA(0x5a8a63), SNOWY_TAIGA(0xb6d1c1), SNOWY_PLAINS(0xeef3f3),
		DESERT(0xe0c878), SAVANNA(0xb7b261), JUNGLE(0x2f9a2f),
		HILLS(0x7b8b72), SNOWY_SLOPES(0xdce6ec), STONY_PEAKS(0x8c8c8c), FROZEN_PEAKS(0xf4f8fb),
		ROAD(0xb38b5b);

		private final int rgb;

		Surface(int rgb) {
			this.rgb = rgb;
		}

		public int rgb() {
			return rgb;
		}

		/** Ocean and river surfaces: shaded by depth, not by relief. */
		public boolean water() {
			return this == DEEP_OCEAN || this == OCEAN || this == WARM_OCEAN || this == FROZEN_OCEAN || this == RIVER || this == FROZEN_RIVER;
		}
	}

	private static final Surface[] SURFACES = Surface.values();

	private static final Map<String, Surface> BY_BIOME = new HashMap<>();

	static {
		BY_BIOME.put("minecraft:deep_ocean", Surface.DEEP_OCEAN);
		BY_BIOME.put("minecraft:ocean", Surface.OCEAN);
		BY_BIOME.put("minecraft:warm_ocean", Surface.WARM_OCEAN);
		BY_BIOME.put("minecraft:frozen_ocean", Surface.FROZEN_OCEAN);
		BY_BIOME.put("minecraft:river", Surface.RIVER);
		BY_BIOME.put("minecraft:frozen_river", Surface.FROZEN_RIVER);
		BY_BIOME.put("minecraft:beach", Surface.BEACH);
		BY_BIOME.put("minecraft:snowy_beach", Surface.SNOWY_BEACH);
		BY_BIOME.put("minecraft:plains", Surface.PLAINS);
		BY_BIOME.put("minecraft:forest", Surface.FOREST);
		BY_BIOME.put("minecraft:dark_forest", Surface.DARK_FOREST);
		BY_BIOME.put("minecraft:swamp", Surface.SWAMP);
		BY_BIOME.put("minecraft:taiga", Surface.TAIGA);
		BY_BIOME.put("minecraft:snowy_taiga", Surface.SNOWY_TAIGA);
		BY_BIOME.put("minecraft:snowy_plains", Surface.SNOWY_PLAINS);
		BY_BIOME.put("minecraft:desert", Surface.DESERT);
		BY_BIOME.put("minecraft:savanna", Surface.SAVANNA);
		BY_BIOME.put("minecraft:jungle", Surface.JUNGLE);
		BY_BIOME.put("minecraft:windswept_hills", Surface.HILLS);
		BY_BIOME.put("minecraft:snowy_slopes", Surface.SNOWY_SLOPES);
		BY_BIOME.put("minecraft:stony_peaks", Surface.STONY_PEAKS);
		BY_BIOME.put("minecraft:frozen_peaks", Surface.FROZEN_PEAKS);
	}

	/** Surface bytes and shade bytes of one tile, row by row (index {@code z * TILE + x}). */
	public record Tile(byte[] surface, byte[] shade) {

		public Tile {
			if (surface.length != TILE * TILE || shade.length != TILE * TILE) {
				throw new IllegalArgumentException("A tile has " + TILE * TILE + " pixels");
			}
		}
	}

	/** Surface class of every biome name (for the colors of the layer views). */
	public static Map<String, Surface> biomeSurfaces() {
		return Map.copyOf(BY_BIOME);
	}

	/** Radius of the window of the smoothing filter (a 9 x 9 window) and number of passes. */
	private static final int FILTER_RADIUS = 4;
	private static final int FILTER_PASSES = 1;
	/** Border around a tile that is computed as well, so that the filter gives the same pixels whichever tile they are in. */
	private static final int PAD = FILTER_RADIUS * FILTER_PASSES;
	private static final int WINDOW = (2 * FILTER_RADIUS + 1) * (2 * FILTER_RADIUS + 1);
	/** A pixel is replaced if its class fills at most 40 percent of the window ... */
	private static final int OWN_MAX = WINDOW * 40 / 100;
	/** ... and another class of the same kind (land or water) fills at least 45 percent. */
	private static final int OTHER_MIN = WINDOW * 45 / 100;

	private PlanRaster() {
	}

	private static boolean linear(Surface s) {
		return s == Surface.ROAD || s == Surface.RIVER || s == Surface.FROZEN_RIVER;
	}

	private static boolean beach(Surface s) {
		return s == Surface.BEACH || s == Surface.SNOWY_BEACH;
	}

	/**
	 * Removes patches that are detached from the mass: the biome of a column depends on fine noise, so at the edge of a
	 * region single pixels and small blobs of another class show up. A pixel whose class fills at most 40 percent of the
	 * 9 x 9 pixels around it, while another class fills at least 45 percent, takes that class. Straight edges, rounded
	 * corners of larger areas and anything bigger than about 5 x 5 pixels stay. Land and water are never exchanged (the coast stays as it is),
	 * roads and rivers are thin on purpose and are neither changed nor counted, and a beach next to water is a
	 * shore and stays.
	 */
	static Surface[] smooth(Surface[] in, boolean[] inside, int n) {
		Surface[] cur = in;
		int[] count = new int[SURFACES.length];
		for (int pass = 0; pass < FILTER_PASSES; pass++) {
			Surface[] out = cur.clone();
			for (int j = FILTER_RADIUS; j < n - FILTER_RADIUS; j++) {
				for (int i = FILTER_RADIUS; i < n - FILTER_RADIUS; i++) {
					int k = j * n + i;
					Surface own = cur[k];
					if (!inside[k] || linear(own)) {
						continue;
					}
					java.util.Arrays.fill(count, 0);
					boolean waterNear = false;
					for (int dj = -FILTER_RADIUS; dj <= FILTER_RADIUS; dj++) {
						for (int di = -FILTER_RADIUS; di <= FILTER_RADIUS; di++) {
							int q = (j + dj) * n + (i + di);
							if (!inside[q]) {
								continue;
							}
							Surface o = cur[q];
							if (o.water()) {
								waterNear = true;
							}
							if (!linear(o) && o.water() == own.water()) {
								count[o.ordinal()]++;
							}
						}
					}
					int best = own.ordinal();
					for (int c = 0; c < count.length; c++) {
						if (count[c] > count[best]) {
							best = c;
						}
					}
					if (best != own.ordinal() && count[own.ordinal()] <= OWN_MAX && count[best] >= OTHER_MIN
							&& !(beach(own) && waterNear)) {
						out[k] = SURFACES[best];
					}
				}
			}
			cur = out;
		}
		return cur;
	}

	/** Blocks per pixel at the zoom level. */
	public static int step(int level) {
		return 1 << level;
	}

	/** Color (0xRRGGBB) of a pixel: base color of the surface times {@code 1 + shade / 256}. */
	public static int rgb(int surface, int shade) {
		int base = SURFACES[Math.max(0, Math.min(SURFACES.length - 1, surface))].rgb;
		double f = 1 + shade / 256.0;
		int r = clamp((int) Math.round(((base >> 16) & 0xFF) * f));
		int g = clamp((int) Math.round(((base >> 8) & 0xFF) * f));
		int b = clamp((int) Math.round((base & 0xFF) * f));
		return (r << 16) | (g << 8) | b;
	}

	private static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}

	public static Surface surfaceOf(Column c) {
		if (c.underwater()) {
			Surface s = BY_BIOME.get(c.biome());
			return s == null || !s.water() ? Surface.OCEAN : s;
		}
		if (c.surface() == Blocks.DIRT_PATH || c.surface() == Blocks.COBBLESTONE) {
			return Surface.ROAD;
		}
		Surface s = BY_BIOME.get(c.biome());
		return s == null ? Surface.PLAINS : s;
	}

	/**
	 * Renders a tile. Pixels outside the world (half of {@code worldSize} to each side of the origin) are {@link Surface#UNKNOWN}.
	 * Thread-safe as far as the sampler is.
	 */
	public static Tile render(TerrainSampler sampler, long worldSize, int level, int tx, int tz) {
		if (level < 0 || level > MAX_LEVEL) {
			throw new IllegalArgumentException("Zoom level " + level);
		}
		int step = step(level);
		long x0 = (long) tx * TILE * step;
		long z0 = (long) tz * TILE * step;
		long half = worldSize / 2;
		int sea = sampler.seaLevel();
		int n = TILE + 2 * PAD;
		// Everything with a border of PAD pixels: one for the relief, a few more for the smoothing filter
		int[] h = new int[n * n];
		boolean[] inside = new boolean[n * n];
		byte[] surface = new byte[TILE * TILE];
		byte[] shade = new byte[TILE * TILE];
		Surface[] surf = new Surface[n * n];
		int[] depth = new int[n * n];
		int[] top = new int[n * n];
		for (int j = 0; j < n; j++) {
			long z = z0 + (long) (j - PAD) * step + step / 2;
			for (int i = 0; i < n; i++) {
				long x = x0 + (long) (i - PAD) * step + step / 2;
				int k = j * n + i;
				if (x < -half || x >= half || z < -half || z >= half) {
					continue;
				}
				inside[k] = true;
				Column c = sampler.column((int) x, (int) z);
				surf[k] = surfaceOf(c);
				top[k] = c.top();
				depth[k] = c.underwater() ? c.water() - 1 - c.top() : 0;
				h[k] = c.underwater() ? c.water() : c.top();
			}
		}
		surf = smooth(surf, inside, n);
		double exaggeration = 0.6 * (1 + level);
		for (int j = 0; j < TILE; j++) {
			for (int i = 0; i < TILE; i++) {
				int k = (j + PAD) * n + (i + PAD);
				int p = j * TILE + i;
				if (!inside[k]) {
					surface[p] = (byte) Surface.UNKNOWN.ordinal();
					continue;
				}
				surface[p] = (byte) surf[k].ordinal();
				double s;
				if (surf[k].water()) {
					s = -0.4 * Math.min(depth[k], 48) / 48.0;
				} else {
					int w = inside[k - 1] ? h[k - 1] : h[k];
					int e = inside[k + 1] ? h[k + 1] : h[k];
					int north = inside[k - n] ? h[k - n] : h[k];
					int south = inside[k + n] ? h[k + n] : h[k];
					// Light from the north-west: a slope that falls towards the north-west (higher in the south-east) is lit
					double slope = (e - w + south - north) / (2.0 * step);
					s = Math.max(-0.45, Math.min(0.45, slope * exaggeration));
					s += Math.max(-0.1, Math.min(0.15, (top[k] - sea) / 500.0));
				}
				shade[p] = (byte) Math.max(-127, Math.min(127, Math.round(s * 256)));
			}
		}
		return new Tile(surface, shade);
	}
}
