package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.Box;

/**
 * The part of a parent feature where all queries of a plot type hold, on a grid of square cells (design doc, section 39). A
 * point is eligible if the cell it lies in is. The cell size follows from the smallest plot so that plots span several cells,
 * and is made larger for big parents so that the number of cells (and so of evaluations of the queries) stays bounded.
 */
final class PlotRegion {

	/** Decides for a point whether a plot may exist there. */
	interface Query {
		boolean test(double x, double z);
	}

	static final int MAX_CELLS = 60_000;

	private final double minX;
	private final double minZ;
	private final double cell;
	private final int nx;
	private final int nz;
	private final boolean[] eligible;
	private final int count;

	private PlotRegion(double minX, double minZ, double cell, int nx, int nz, boolean[] eligible, int count) {
		this.minX = minX;
		this.minZ = minZ;
		this.cell = cell;
		this.nx = nx;
		this.nz = nz;
		this.eligible = eligible;
		this.count = count;
	}

	/** Cell size for a smallest plot area and the size of the search area: a quarter of the smallest plot's edge, at least 2 blocks. */
	static double cellSize(Box bounds, double areaMin) {
		double wanted = Math.max(2, Math.sqrt(areaMin) / 4);
		double w = Math.max(1, bounds.maxX() - bounds.minX());
		double h = Math.max(1, bounds.maxZ() - bounds.minZ());
		double minForLimit = Math.sqrt(w * h / MAX_CELLS);
		return Math.ceil(Math.max(wanted, minForLimit));
	}

	static PlotRegion build(Box bounds, double cell, Query query) {
		int nx = Math.max(1, (int) Math.ceil((bounds.maxX() - bounds.minX()) / cell));
		int nz = Math.max(1, (int) Math.ceil((bounds.maxZ() - bounds.minZ()) / cell));
		boolean[] eligible = new boolean[nx * nz];
		int count = 0;
		for (int iz = 0; iz < nz; iz++) {
			for (int ix = 0; ix < nx; ix++) {
				double x = bounds.minX() + (ix + 0.5) * cell;
				double z = bounds.minZ() + (iz + 0.5) * cell;
				if (query.test(x, z)) {
					eligible[iz * nx + ix] = true;
					count++;
				}
			}
		}
		return new PlotRegion(bounds.minX(), bounds.minZ(), cell, nx, nz, eligible, count);
	}

	double cell() {
		return cell;
	}

	/** Area of all eligible cells in blocks squared. */
	double area() {
		return count * cell * cell;
	}

	boolean isEmpty() {
		return count == 0;
	}

	boolean at(double x, double z) {
		int ix = (int) Math.floor((x - minX) / cell);
		int iz = (int) Math.floor((z - minZ) / cell);
		return ix >= 0 && iz >= 0 && ix < nx && iz < nz && eligible[iz * nx + ix];
	}

	/** Center of a random eligible cell. The region must not be empty. */
	double[] randomPoint(Rng rng) {
		int k = rng.nextInt(count);
		for (int i = 0; i < eligible.length; i++) {
			if (eligible[i] && k-- == 0) {
				return new double[] {minX + (i % nx + 0.5) * cell, minZ + (i / nx + 0.5) * cell};
			}
		}
		throw new IllegalStateException("unreachable");
	}

	/**
	 * Eligible points ordered by distance to ({@code x}, {@code z}): the point itself first if it is eligible, then the cell
	 * centers. Ties go by position, so the order is the same everywhere.
	 */
	java.util.List<double[]> byDistance(double x, double z, boolean nearestFirst) {
		java.util.List<double[]> out = new java.util.ArrayList<>(count + 1);
		for (int i = 0; i < eligible.length; i++) {
			if (eligible[i]) {
				out.add(new double[] {minX + (i % nx + 0.5) * cell, minZ + (i / nx + 0.5) * cell});
			}
		}
		java.util.Comparator<double[]> byD = java.util.Comparator.comparingDouble(p -> Math.hypot(p[0] - x, p[1] - z));
		out.sort((nearestFirst ? byD : byD.reversed()).thenComparingDouble(p -> p[0]).thenComparingDouble(p -> p[1]));
		if (nearestFirst && at(x, z)) {
			out.add(0, new double[] {x, z});
		}
		return out;
	}
}
