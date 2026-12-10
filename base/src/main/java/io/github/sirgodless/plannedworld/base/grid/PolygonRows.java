package io.github.sirgodless.plannedworld.base.grid;

import java.util.Arrays;

/**
 * A polygon with its edge crossings per row of a grid (scanline, even-odd rule). Row {@code r} has its centre at
 * {@code z = -half + (r + 0.5) * cell}; {@link #contains} answers for a point on such a row by binary search. Used to
 * rasterise polygons (continents, landforms) onto grids of any origin.
 */
public final class PolygonRows {

	public final double minX;
	public final double maxX;
	public final double minZ;
	public final double maxZ;
	/** CSR: crossings of row r are {@code xs[rowStart[r] .. rowStart[r + 1]]}, sorted. */
	public final int[] rowStart;
	public final double[] xs;

	public PolygonRows(double[] px, double[] pz, double half, double cell, int rows) {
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

	public boolean contains(double x, int row) {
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
