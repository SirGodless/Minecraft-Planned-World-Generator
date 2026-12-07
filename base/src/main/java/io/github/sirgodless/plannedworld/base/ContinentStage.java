package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.PlacedFeature;
import io.github.sirgodless.plannedworld.api.Stage;
import io.github.sirgodless.plannedworld.api.StageContext;
import io.github.sirgodless.plannedworld.api.StandardFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Writes the signed distance to the coast ({@link StandardFields#COAST_DISTANCE}) from the continent polygons. Without
 * any continent in the plan, a rounded rectangle inset from the world border serves as the implicit continent, so that
 * land never reaches the border.
 *
 * <p>The distance is exact (to the polygon edges) up to {@link StandardFields#COAST_RANGE}; the sign comes from a scanline
 * parity test per row of cells. Overlapping continents are not merged: the distance to the edge of each polygon counts.
 */
final class ContinentStage implements Stage {

	private static final Id ID = new Id("plannedworld", "continents");
	/** Edge length of the buckets that hold the segments; at least the clamp range, so the 3x3 neighbourhood is enough. */
	private static final double BUCKET = StandardFields.COAST_RANGE;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(StandardFields.COAST_DISTANCE);
	}

	/** Distance of the implicit continent from the world border in blocks. */
	static double implicitInset(long worldSize) {
		return Math.max(128, Math.min(640, worldSize * 0.1));
	}

	@Override
	public void run(StageContext ctx) {
		List<PlacedFeature> continents = ctx.features().byType(BaseFeatures.CONTINENT);
		double half = ctx.worldSize() / 2.0;
		var field = ctx.field(StandardFields.COAST_DISTANCE);
		if (continents.isEmpty()) {
			double hw = half - implicitInset(ctx.worldSize());
			field.fill((x, z) -> {
				double qx = Math.abs(x) - hw;
				double qz = Math.abs(z) - hw;
				double outside = Math.hypot(Math.max(qx, 0), Math.max(qz, 0));
				double sdf = outside + Math.min(Math.max(qx, qz), 0);
				return clamp(-sdf);
			});
			return;
		}
		Coast coast = new Coast(continents, half, field.cellBlocks(), ctx.worldSize());
		field.fill(coast::signedDistance);
	}

	private static double clamp(double d) {
		return Math.max(-StandardFields.COAST_RANGE, Math.min(StandardFields.COAST_RANGE, d));
	}

	/** Polygon of a continent with its crossings per cell row (scanline parity). */
	private static final class Ring {
		final double minX;
		final double maxX;
		final double minZ;
		final double maxZ;
		/** CSR: crossings of row r are {@code xs[rowStart[r] .. rowStart[r + 1]]}, sorted. */
		final int[] rowStart;
		final double[] xs;

		Ring(double[] px, double[] pz, double half, double cell, int rows) {
			int n = px.length;
			double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
			for (int i = 0; i < n; i++) {
				x0 = Math.min(x0, px[i]);
				x1 = Math.max(x1, px[i]);
				z0 = Math.min(z0, pz[i]);
				z1 = Math.max(z1, pz[i]);
			}
			minX = x0;
			maxX = x1;
			minZ = z0;
			maxZ = z1;
			int[] start = new int[rows + 1];
			double[] xsOut = null;
			// pass 1 counts the crossings per row, pass 2 stores them
			for (int pass = 0; pass < 2; pass++) {
				int[] fill = null;
				double[] out = null;
				if (pass == 1) {
					int sum = 0;
					for (int r = 0; r <= rows; r++) {
						int c = start[r];
						start[r] = sum;
						sum += c;
					}
					fill = Arrays.copyOf(start, rows + 1);
					out = new double[sum];
				}
				for (int i = 0, j = n - 1; i < n; j = i++) {
					double zi = pz[i];
					double zj = pz[j];
					if (zi == zj) {
						continue;
					}
					double lo = Math.min(zi, zj);
					double hi = Math.max(zi, zj);
					// rows whose centre z satisfies lo <= z < hi
					int rLo = (int) Math.max(0, Math.ceil((lo + half) / cell - 0.5));
					int rHi = (int) Math.min(rows - 1, Math.ceil((hi + half) / cell - 0.5) - 1);
					for (int r = rLo; r <= rHi; r++) {
						if (pass == 0) {
							start[r]++;
						} else {
							double z = -half + (r + 0.5) * cell;
							out[fill[r]++] = px[i] + (z - zi) * (px[j] - px[i]) / (zj - zi);
						}
					}
				}
				if (pass == 1) {
					for (int r = 0; r < rows; r++) {
						Arrays.sort(out, start[r], start[r + 1]);
					}
					xsOut = out;
				}
			}
			rowStart = start;
			xs = xsOut;
		}

		boolean contains(double x, int row) {
			int lo = rowStart[row];
			int hi = rowStart[row + 1];
			// number of crossings left of x
			int a = lo;
			int b = hi;
			while (a < b) {
				int m = (a + b) >>> 1;
				if (xs[m] < x) {
					a = m + 1;
				} else {
					b = m;
				}
			}
			return ((a - lo) & 1) == 1;
		}
	}

	/** Distance query over all continents. Read-only after construction, safe for parallel use. */
	private static final class Coast {
		final double half;
		final double cell;
		final int rows;
		final List<Ring> rings = new ArrayList<>();
		final double[] ax;
		final double[] az;
		final double[] bx;
		final double[] bz;
		final int buckets;
		/** CSR over the buckets: segment indices. */
		final int[] bucketStart;
		final int[] bucketSegs;

		Coast(List<PlacedFeature> continents, double half, int cellBlocks, long worldSize) {
			this.half = half;
			this.cell = cellBlocks;
			this.rows = (int) (worldSize / cellBlocks);
			List<double[]> segs = new ArrayList<>();
			for (PlacedFeature f : continents) {
				if (!(f.geometry() instanceof Geometry.Polygon pg)) {
					continue;
				}
				int n = pg.ring().size();
				double[] px = new double[n];
				double[] pz = new double[n];
				for (int i = 0; i < n; i++) {
					px[i] = pg.ring().get(i).x();
					pz[i] = pg.ring().get(i).z();
				}
				rings.add(new Ring(px, pz, half, cell, rows));
				for (int i = 0, j = n - 1; i < n; j = i++) {
					segs.add(new double[] {px[j], pz[j], px[i], pz[i]});
				}
			}
			int m = segs.size();
			ax = new double[m];
			az = new double[m];
			bx = new double[m];
			bz = new double[m];
			for (int i = 0; i < m; i++) {
				double[] s = segs.get(i);
				ax[i] = s[0];
				az[i] = s[1];
				bx[i] = s[2];
				bz[i] = s[3];
			}
			buckets = (int) Math.ceil(worldSize / BUCKET);
			int[] count = new int[buckets * buckets + 1];
			int[] segsOut = null;
			for (int pass = 0; pass < 2; pass++) {
				int[] fill = null;
				int[] out = null;
				if (pass == 1) {
					int sum = 0;
					for (int b = 0; b < count.length; b++) {
						int c = count[b];
						count[b] = sum;
						sum += c;
					}
					fill = Arrays.copyOf(count, count.length);
					out = new int[sum];
				}
				for (int i = 0; i < m; i++) {
					// every bucket that the segment's bounding box, widened by the range, touches
					int bx0 = bucket(Math.min(ax[i], bx[i]) - StandardFields.COAST_RANGE);
					int bx1 = bucket(Math.max(ax[i], bx[i]) + StandardFields.COAST_RANGE);
					int bz0 = bucket(Math.min(az[i], bz[i]) - StandardFields.COAST_RANGE);
					int bz1 = bucket(Math.max(az[i], bz[i]) + StandardFields.COAST_RANGE);
					for (int z = bz0; z <= bz1; z++) {
						for (int x = bx0; x <= bx1; x++) {
							int b = z * buckets + x;
							if (pass == 0) {
								count[b]++;
							} else {
								out[fill[b]++] = i;
							}
						}
					}
				}
				if (pass == 1) {
					segsOut = out;
				}
			}
			bucketStart = count;
			bucketSegs = segsOut;
		}

		private int bucket(double w) {
			return (int) Math.max(0, Math.min(buckets - 1, Math.floor((w + half) / BUCKET)));
		}

		double signedDistance(double x, double z) {
			double best = StandardFields.COAST_RANGE * StandardFields.COAST_RANGE;
			int b = bucket(z) * buckets + bucket(x);
			for (int k = bucketStart[b]; k < bucketStart[b + 1]; k++) {
				int i = bucketSegs[k];
				double dx = bx[i] - ax[i];
				double dz = bz[i] - az[i];
				double len2 = dx * dx + dz * dz;
				double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax[i]) * dx + (z - az[i]) * dz) / len2));
				double ex = x - (ax[i] + t * dx);
				double ez = z - (az[i] + t * dz);
				double d2 = ex * ex + ez * ez;
				if (d2 < best) {
					best = d2;
				}
			}
			double d = Math.sqrt(best);
			int row = (int) Math.floor((z + half) / cell);
			boolean inside = false;
			if (row >= 0 && row < rows) {
				for (Ring r : rings) {
					if (z >= r.minZ && z <= r.maxZ && x >= r.minX && x <= r.maxX && r.contains(x, row)) {
						inside = true;
						break;
					}
				}
			}
			return inside ? d : -d;
		}
	}
}
