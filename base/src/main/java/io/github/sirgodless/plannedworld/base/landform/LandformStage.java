package io.github.sirgodless.plannedworld.base.landform;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.math.Smooth;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.base.BaseFeatures;
import io.github.sirgodless.plannedworld.base.grid.PolygonRows;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Writes the landform class ({@link StandardFields#LANDFORM}) and the height that the landforms add to the base height
 * ({@link StandardFields#LANDFORM_HEIGHT}) from the landform polygons of the plan (mountains, plateau, water area, plain).
 *
 * <p>The polygons are rasterised on the coarse grid, the smaller polygon winning where they overlap. The offset is smooth:
 * the amount of every landform (its height or depth, times its mask) is blurred over a few cells, so the edges are ramps and
 * not steps. Mountains multiply the amount by a ridge shape of seeded noise; positive amounts fade out towards the coast, so
 * no cliff stands in the sea. The effect goes into the coarse base height, not into the fine feature layers: a landform
 * covers thousands of blocks in each direction, and one cell per block would cost gigabytes.
 */
public final class LandformStage implements Stage {

	private static final Id ID = new Id("plannedworld", "landforms");
	/** Radius of the blur in cells of 32 blocks; applied twice, so a ramp is about 280 blocks wide. */
	private static final int BLUR = 4;
	/** Distance from the coast over which raised landforms rise to their full height. */
	private static final double COAST_FADE = 400;
	/** Height of the plain above sea level that a water area has to dig through (see {@link BaseFieldsStage}). */
	static final double PLAIN_HEIGHT = 12;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> readsFields() {
		return Set.of(StandardFields.COAST_DISTANCE);
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(StandardFields.LANDFORM, StandardFields.LANDFORM_HEIGHT);
	}

	private record Area(PlacedFeature placed, int landform, double amount) {
	}

	@Override
	public void run(StageContext ctx) {
		FieldGrid classField = ctx.field(StandardFields.LANDFORM);
		FieldGrid heightField = ctx.field(StandardFields.LANDFORM_HEIGHT);
		FieldGrid coast = ctx.field(StandardFields.COAST_DISTANCE);
		int n = classField.cellsPerSide();
		double cell = classField.cellBlocks();
		double half = ctx.worldSize() / 2.0;
		List<Area> areas = new ArrayList<>();
		collect(ctx, BaseFeatures.PLAIN, StandardFields.LANDFORM_PLAIN, null, areas);
		collect(ctx, BaseFeatures.MOUNTAINS, StandardFields.LANDFORM_MOUNTAINS, "height", areas);
		collect(ctx, BaseFeatures.PLATEAU, StandardFields.LANDFORM_PLATEAU, "height", areas);
		collect(ctx, BaseFeatures.WATER_AREA, StandardFields.LANDFORM_WATER, "depth", areas);
		// Larger first, so that the smaller landform wins where they overlap
		areas.sort(Comparator.<Area>comparingDouble(a -> -boundsArea(a.placed())).thenComparing(a -> a.placed().feature().id()));
		byte[] cls = new byte[n * n];
		float[] amount = new float[n * n];
		for (Area a : areas) {
			if (!(a.placed().geometry() instanceof Geometry.Polygon pg)) {
				continue;
			}
			int m = pg.ring().size();
			double[] px = new double[m];
			double[] pz = new double[m];
			for (int i = 0; i < m; i++) {
				px[i] = pg.ring().get(i).x();
				pz[i] = pg.ring().get(i).z();
			}
			PolygonRows ring = new PolygonRows(px, pz, half, cell, n);
			int r0 = clampCell((int) Math.floor((ring.minZ + half) / cell), n);
			int r1 = clampCell((int) Math.floor((ring.maxZ + half) / cell), n);
			int c0 = clampCell((int) Math.floor((ring.minX + half) / cell), n);
			int c1 = clampCell((int) Math.floor((ring.maxX + half) / cell), n);
			for (int row = r0; row <= r1; row++) {
				for (int col = c0; col <= c1; col++) {
					double x = -half + (col + 0.5) * cell;
					if (ring.contains(x, row)) {
						cls[row * n + col] = (byte) a.landform();
						amount[row * n + col] = (float) a.amount();
					}
				}
			}
		}
		float[] mountains = new float[n * n];
		float[] plateau = new float[n * n];
		float[] water = new float[n * n];
		float[] waterDepth = new float[n * n];
		for (int i = 0; i < n * n; i++) {
			switch (cls[i]) {
				case StandardFields.LANDFORM_MOUNTAINS -> mountains[i] = amount[i];
				case StandardFields.LANDFORM_PLATEAU -> plateau[i] = amount[i];
				case StandardFields.LANDFORM_WATER -> {
					water[i] = 1;
					waterDepth[i] = amount[i];
				}
				default -> {
				}
			}
		}
		blur(mountains, n);
		blur(plateau, n);
		blur(water, n);
		blur(waterDepth, n);
		long seed = ctx.seed();
		for (int row = 0; row < n; row++) {
			for (int col = 0; col < n; col++) {
				int i = row * n + col;
				double x = -half + (col + 0.5) * cell;
				double z = -half + (row + 0.5) * cell;
				classField.set(col, row, cls[i]);
				double offset = 0;
				if (mountains[i] > 0 || plateau[i] > 0) {
					double raised = mountains[i] * ridge(seed, x, z) + plateau[i];
					offset += raised * Smooth.step(coast.get(col, row) / COAST_FADE);
				}
				offset -= PLAIN_HEIGHT * water[i] + waterDepth[i];
				heightField.set(col, row, offset);
			}
		}
	}

	private static void collect(StageContext ctx, Id type, int landform, String param, List<Area> out) {
		FeatureType t = ctx.featureType(type).orElse(null);
		for (PlacedFeature f : ctx.features().byType(type)) {
			double amount = param == null || t == null ? 0 : t.numberParam(f.feature(), param);
			out.add(new Area(f, landform, amount));
		}
	}

	private static double boundsArea(PlacedFeature f) {
		return (f.bounds().maxX() - f.bounds().minX()) * (f.bounds().maxZ() - f.bounds().minZ());
	}

	private static int clampCell(int c, int n) {
		return Math.max(0, Math.min(n - 1, c));
	}

	/** Ridges and peaks, 0.15 to 1: ridged noise (the crest of a noise band) with a little detail. */
	static double ridge(long seed, double x, double z) {
		double band = ValueNoise.fbm(seed, 10, x / 1500.0, z / 1500.0, 4);
		double crest = Math.max(0, Math.min(1, (1 - Math.abs(2 * band - 1) - 0.5) * 2));
		double detail = Math.max(0, Math.min(1, (ValueNoise.fbm(seed, 11, x / 500.0, z / 500.0, 3) - 0.3) / 0.4));
		return 0.15 + 0.65 * crest * crest + 0.2 * detail;
	}

	/** Box blur of radius {@link #BLUR}, two passes, outside the grid counts as zero. */
	private static void blur(float[] a, int n) {
		for (int pass = 0; pass < 2; pass++) {
			float[] line = new float[n + 1];
			for (int row = 0; row < n; row++) {
				for (int col = 0; col < n; col++) {
					line[col + 1] = line[col] + a[row * n + col];
				}
				for (int col = 0; col < n; col++) {
					a[row * n + col] = (line[Math.min(n, col + BLUR + 1)] - line[Math.max(0, col - BLUR)]) / (2 * BLUR + 1);
				}
			}
			for (int col = 0; col < n; col++) {
				for (int row = 0; row < n; row++) {
					line[row + 1] = line[row] + a[row * n + col];
				}
				for (int row = 0; row < n; row++) {
					a[row * n + col] = (line[Math.min(n, row + BLUR + 1)] - line[Math.max(0, row - BLUR)]) / (2 * BLUR + 1);
				}
			}
		}
	}
}
