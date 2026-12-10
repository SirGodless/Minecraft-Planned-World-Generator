package io.github.sirgodless.plannedworld.base.landform;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.base.BaseFeatures;
import io.github.sirgodless.plannedworld.base.grid.MaskOutline;
import io.github.sirgodless.plannedworld.base.grid.PolygonRows;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;

/**
 * Random mode for landforms (terrain redesign, section 12, milestone 9b): every continent is split into regions by growing
 * seeds inside its outline (cheapest-path growth with noisy costs, so the borders are irregular). Each region gets a landform:
 * plain (no polygon, class 0 is the default), mountains, plateau or water area. The border of a region becomes a polygon with
 * the same tracing as the continents ({@link MaskOutline}).
 *
 * <p>Runs in phase 1, after the continents of phase 0. It makes nothing if the document has a landform polygon of its own
 * or blocks all landform types. Hand-placed continents work like generated ones.
 */
public final class LandformGenerator implements FeatureGenerator {

	static final Id ID = new Id("plannedworld", "landforms");
	/** Cells per side of the grid over the bounding box of a continent. */
	static final int GRID = 192;
	/** Square metres of continent per seed; the seed count is clamped to {@link #MIN_SEEDS}..{@link #MAX_SEEDS}. */
	private static final double AREA_PER_SEED = 3.0e6;
	private static final int MIN_SEEDS = 3;
	private static final int MAX_SEEDS = 60;
	/** Probabilities of the landform of a seed: mountains, plateau, water area; the rest is plain. */
	private static final double P_MOUNTAINS = 0.30;
	private static final double P_PLATEAU = 0.10;
	private static final double P_WATER = 0.10;
	/** Regions below this many square blocks are not written (they are plain, as before). */
	private static final double MIN_AREA = 400.0 * 400.0;
	/** Attempts of the contour per region (detail and tolerance in cells). */
	private static final double[][] LADDER = {{0.25, 0.25}, {0, 0.25}, {0, 0.1}, {0, 0.03}};

	private static final int NONE = -1;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public int phase() {
		return Tiers.phaseOf(Tiers.LANDFORM);
	}

	@Override
	public Set<Id> produces() {
		return Set.of(BaseFeatures.MOUNTAINS, BaseFeatures.PLATEAU, BaseFeatures.WATER_AREA);
	}

	@Override
	public List<Feature> generate(GeneratorContext ctx) {
		boolean any = false;
		for (Id type : produces()) {
			any |= !ctx.blocked(type);
		}
		if (!any || !ctx.features().byType(BaseFeatures.MOUNTAINS).isEmpty() || !ctx.features().byType(BaseFeatures.PLATEAU).isEmpty()
				|| !ctx.features().byType(BaseFeatures.WATER_AREA).isEmpty() || !ctx.features().byType(BaseFeatures.PLAIN).isEmpty()) {
			return List.of();
		}
		List<PlacedFeature> continents = new ArrayList<>();
		for (PlacedFeature p : ctx.features().byType(BaseFeatures.CONTINENT)) {
			if (p.parentId() == null && p.geometry() instanceof Geometry.Polygon) {
				continents.add(p);
			}
		}
		List<Feature> out = new ArrayList<>();
		int mountains = 0;
		int plateaus = 0;
		int waters = 0;
		for (PlacedFeature continent : continents) {
			Rng rng = ctx.random("landforms/" + continent.feature().id());
			for (Region r : regions(continent, rng)) {
				Id type = switch (r.landform) {
					case StandardFields.LANDFORM_MOUNTAINS -> BaseFeatures.MOUNTAINS;
					case StandardFields.LANDFORM_PLATEAU -> BaseFeatures.PLATEAU;
					default -> BaseFeatures.WATER_AREA;
				};
				if (ctx.blocked(type)) {
					continue;
				}
				String name;
				Map<String, ParamValue> params = new TreeMap<>();
				switch (r.landform) {
					case StandardFields.LANDFORM_MOUNTAINS -> {
						name = String.format("mountains_%02d", ++mountains);
						params.put("height", new ParamValue.Num(Math.round(180 + 200 * r.draw)));
					}
					case StandardFields.LANDFORM_PLATEAU -> {
						name = String.format("plateau_%02d", ++plateaus);
						params.put("height", new ParamValue.Num(Math.round(50 + 60 * r.draw)));
					}
					default -> {
						name = String.format("water_%02d", ++waters);
						params.put("depth", new ParamValue.Num(Math.round(15 + 25 * r.draw)));
					}
				}
				out.add(Feature.create(name, type, r.ring.toPolygon()).withParams(params)
						.withOrigin(Feature.Origin.generated(ID.toString())));
			}
		}
		return out;
	}

	/** A region of a continent with a landform and its outline. */
	record Region(int landform, double draw, MaskOutline.Ring ring) {
	}

	/** The mountains, plateau and water regions of one continent, in a fixed order (by landform, then by first vertex). */
	static List<Region> regions(PlacedFeature continent, Rng rng) {
		Geometry.Polygon poly = (Geometry.Polygon) continent.geometry();
		int m = poly.ring().size();
		double[] px = new double[m];
		double[] pz = new double[m];
		for (int i = 0; i < m; i++) {
			px[i] = poly.ring().get(i).x();
			pz[i] = poly.ring().get(i).z();
		}
		double minX = continent.bounds().minX();
		double maxX = continent.bounds().maxX();
		double minZ = continent.bounds().minZ();
		double maxZ = continent.bounds().maxZ();
		double side = Math.max(maxX - minX, maxZ - minZ);
		double cell = side / (GRID - 2);
		// One cell of margin on every side, so that the contour of a region at the continent border closes
		double originX = (minX + maxX) / 2 - GRID * cell / 2;
		double originZ = (minZ + maxZ) / 2 - GRID * cell / 2;
		PolygonRows ring = new PolygonRows(px, pz, -originZ, cell, GRID);
		boolean[] land = new boolean[GRID * GRID];
		int landCells = 0;
		for (int row = 0; row < GRID; row++) {
			for (int col = 0; col < GRID; col++) {
				if (ring.contains(originX + (col + 0.5) * cell, row)) {
					land[row * GRID + col] = true;
					landCells++;
				}
			}
		}
		double area = landCells * cell * cell;
		int seeds = (int) Math.max(MIN_SEEDS, Math.min(MAX_SEEDS, Math.round(area / AREA_PER_SEED)));
		if (landCells < seeds) {
			return List.of();
		}
		long noiseSeed = rng.nextLong();
		int[] owner = grow(land, seeds, rng, noiseSeed);
		int[] kind = new int[seeds];
		double[] draw = new double[seeds];
		for (int s = 0; s < seeds; s++) {
			double u = rng.nextDouble();
			draw[s] = rng.nextDouble();
			if (u < P_MOUNTAINS) {
				kind[s] = StandardFields.LANDFORM_MOUNTAINS;
			} else if (u < P_MOUNTAINS + P_PLATEAU) {
				kind[s] = StandardFields.LANDFORM_PLATEAU;
			} else if (u < P_MOUNTAINS + P_PLATEAU + P_WATER) {
				kind[s] = StandardFields.LANDFORM_WATER;
			} else {
				kind[s] = StandardFields.LANDFORM_PLAIN;
			}
		}
		List<Region> out = new ArrayList<>();
		for (int s = 0; s < seeds; s++) {
			if (kind[s] == StandardFields.LANDFORM_PLAIN) {
				continue;
			}
			byte[] mask = new byte[GRID * GRID];
			int count = 0;
			for (int i = 0; i < mask.length; i++) {
				if (owner[i] == s) {
					mask[i] = 1;
					count++;
				}
			}
			if (count * cell * cell < MIN_AREA) {
				continue;
			}
			for (MaskOutline.Ring raw : MaskOutline.trace(GRID, mask, originX, originZ, cell)) {
				MaskOutline.Ring r = MaskOutline.validRing(raw, cell, noiseSeed, LADDER);
				if (r != null && r.area() >= MIN_AREA) {
					out.add(new Region(kind[s], draw[s], r));
				}
			}
		}
		out.sort(Comparator.<Region>comparingInt(r -> r.landform()).thenComparingDouble(r -> r.ring().z()[0])
				.thenComparingDouble(r -> r.ring().x()[0]));
		return out;
	}

	/**
	 * Cheapest-path growth from {@code seeds} start cells inside the land: every land cell gets the seed that reaches it with the
	 * lowest cost. The cost of a step is 1 times a noisy factor, so the borders between the regions are irregular.
	 */
	private static int[] grow(boolean[] land, int seeds, Rng rng, long noiseSeed) {
		int n = GRID;
		int[] owner = new int[n * n];
		Arrays.fill(owner, NONE);
		float[] cost = new float[n * n];
		Arrays.fill(cost, Float.MAX_VALUE);
		PriorityQueue<long[]> queue = new PriorityQueue<>((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
		int placed = 0;
		int tries = 0;
		List<int[]> starts = new ArrayList<>();
		while (placed < seeds && tries < seeds * 200) {
			tries++;
			int cx = rng.nextInt(n);
			int cz = rng.nextInt(n);
			if (!land[cz * n + cx]) {
				continue;
			}
			// Seeds keep a minimum distance, relaxed as the tries run out
			double minDist = n * 0.8 / Math.sqrt(seeds) * Math.max(0.15, 1 - tries / (seeds * 200.0));
			boolean far = true;
			for (int[] s : starts) {
				double dx = s[0] - cx;
				double dz = s[1] - cz;
				if (dx * dx + dz * dz < minDist * minDist) {
					far = false;
					break;
				}
			}
			if (far) {
				starts.add(new int[] {cx, cz});
				placed++;
			}
		}
		// Not enough seeds found (very thin continent): fill up with the first free land cells
		for (int i = 0; placed < seeds && i < n * n; i++) {
			if (land[i]) {
				boolean used = false;
				for (int[] s : starts) {
					used |= s[1] * n + s[0] == i;
				}
				if (!used) {
					starts.add(new int[] {i % n, i / n});
					placed++;
				}
			}
		}
		for (int s = 0; s < starts.size(); s++) {
			int idx = starts.get(s)[1] * n + starts.get(s)[0];
			cost[idx] = 0;
			owner[idx] = s;
			queue.add(new long[] {0, idx, s});
		}
		int[] dx = {1, -1, 0, 0};
		int[] dz = {0, 0, 1, -1};
		while (!queue.isEmpty()) {
			long[] top = queue.poll();
			int idx = (int) top[1];
			if (top[0] > Math.round(cost[idx] * 1000.0) || owner[idx] != (int) top[2]) {
				continue;
			}
			int x = idx % n;
			int z = idx / n;
			for (int d = 0; d < 4; d++) {
				int nx = x + dx[d];
				int nz = z + dz[d];
				if (nx < 0 || nz < 0 || nx >= n || nz >= n || !land[nz * n + nx]) {
					continue;
				}
				double noise = ValueNoise.fbm(noiseSeed, 11, nx / 14.0, nz / 14.0, 3) * 0.9
						+ ValueNoise.value(noiseSeed, 12, nx / 4.0, nz / 4.0) * 0.4;
				float next = cost[idx] + (float) (0.45 + 1.3 * noise);
				int nIdx = nz * n + nx;
				if (next < cost[nIdx]) {
					cost[nIdx] = next;
					owner[nIdx] = (int) top[2];
					queue.add(new long[] {Math.round(next * 1000.0), nIdx, top[2]});
				}
			}
		}
		return owner;
	}
}
