package io.github.sirgodless.plannedworld.base.continent;

import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Land mask of a world on a coarse square grid, made by growing blobs (terrain redesign, section 11).
 *
 * <p>The seed produces blobs (land or water, with a growth speed). Every blob grows until nothing is free any more; a cell
 * belongs to the blob that reaches it first (weighted distance over 8 neighbours, with noisy step costs at two scales, which
 * makes the borders irregular). A ring of slow water blobs sits on the world border, so land never touches it. A majority
 * filter smooths the result, specks are removed and water that does not connect to the border is filled with land (a
 * polygon has no holes). If the land share is below the minimum, the speed of all land blobs is multiplied by a common
 * factor, found by a bisection, so that the layout stays the same and only the land grows.
 *
 * <p>The result depends only on the arguments and the random stream. It does not depend on the thread count (the
 * computation is sequential).
 */
public final class ContinentLayout {

	/** Hard bounds of the settings. */
	static final int MIN_BLOBS = 4;
	static final int MAX_BLOBS = 250;
	/** Resolution of the prototype, to which the size-dependent constants refer. */
	private static final double PROTOTYPE_N = 320;
	private static final int[][] NEIGHBOURS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
	/** Highest speed factor of the land blobs when the minimum land share is not reached. */
	private static final double MAX_FACTOR = 8;
	private static final int BISECTION_STEPS = 8;

	/** Settings of the layout. */
	record Params(int blobs, double landBlobShare, double irregularity, double marginShare, int smoothPasses, double minLandShare) {
		Params {
			if (blobs < MIN_BLOBS || blobs > MAX_BLOBS) {
				throw new IllegalArgumentException("blobs " + blobs + " outside " + MIN_BLOBS + " to " + MAX_BLOBS);
			}
		}

		/** Defaults: the number of blobs grows with the world side, 16 at 16384 blocks. */
		static Params defaults(long worldSize) {
			int blobs = (int) Math.max(MIN_BLOBS, Math.min(MAX_BLOBS, Math.round(16.0 * worldSize / 16384.0)));
			return new Params(blobs, 0.45, 0.7, 0.06, 1, 0.30);
		}
	}

	/**
	 * @param land mask, row by row ({@code z * n + x}), 1 for land
	 * @param share land share of the grid
	 * @param factor speed factor of the land blobs that was needed (1 if none)
	 * @param reached whether the minimum land share was reached
	 * @param noiseSeed seed of the noise of the layout, also used for the detail of the contour
	 */
	public record Result(int n, byte[] land, double share, double factor, boolean reached, long noiseSeed) {
	}

	private record Blob(boolean land, double speed, double x, double z, boolean ring) {
	}

	private final int n;
	private final Params params;
	private final long noiseSeed;
	private final List<Blob> blobs = new ArrayList<>();
	private final float[] cost;
	private final int[] bandOwner; // blob index of the ring band, -1 outside the band
	private final double scale;

	/** Grid of {@code n x n} cells. Uses the random stream for the layout and the noise seed. */
	static Result generate(int n, Rng rng, Params p) {
		ContinentLayout layout = new ContinentLayout(n, rng, p);
		Result first = layout.run(1);
		if (first.share() >= p.minLandShare() || p.minLandShare() <= 0) {
			return first;
		}
		Result top = layout.run(MAX_FACTOR);
		if (top.share() < p.minLandShare()) {
			return new Result(n, top.land(), top.share(), MAX_FACTOR, false, top.noiseSeed());
		}
		double lo = 1;
		double hi = MAX_FACTOR;
		Result best = top;
		for (int step = 0; step < BISECTION_STEPS; step++) {
			double mid = (lo + hi) / 2;
			Result r = layout.run(mid);
			if (r.share() >= p.minLandShare()) {
				hi = mid;
				best = r;
			} else {
				lo = mid;
			}
		}
		return best;
	}

	private ContinentLayout(int n, Rng rng, Params p) {
		this.n = n;
		this.params = p;
		this.scale = n / PROTOTYPE_N;
		this.noiseSeed = rng.nextLong();
		int margin = Math.max(2, (int) Math.round(n * p.marginShare()));
		for (int b = 0; b < p.blobs(); b++) {
			blobs.add(new Blob(rng.nextDouble() < p.landBlobShare(), 0.6 + rng.nextDouble(), 0, 0, false));
		}
		boolean anyLand = false;
		boolean anyWater = false;
		for (Blob b : blobs) {
			anyLand |= b.land();
			anyWater |= !b.land();
		}
		if (!anyLand) {
			blobs.set(0, new Blob(true, blobs.get(0).speed(), 0, 0, false));
		}
		if (!anyWater) {
			int last = blobs.size() - 1;
			blobs.set(last, new Blob(false, blobs.get(last).speed(), 0, 0, false));
		}
		// Spawn points inside the margin, kept apart; the distance is relaxed when the places run out
		double lo = margin + 6 * scale;
		double hi = n - margin - 6 * scale;
		double minDist = n * 0.75 / Math.sqrt(p.blobs());
		for (int b = 0; b < p.blobs(); b++) {
			double x = 0;
			double z = 0;
			int tries = 0;
			while (true) {
				x = lo + rng.nextDouble() * (hi - lo);
				z = lo + rng.nextDouble() * (hi - lo);
				boolean ok = true;
				for (int c = 0; c < b; c++) {
					double dx = blobs.get(c).x() - x;
					double dz = blobs.get(c).z() - z;
					if (Math.sqrt(dx * dx + dz * dz) < minDist) {
						ok = false;
						break;
					}
				}
				if (ok || tries > 60) {
					break;
				}
				tries++;
				if (tries % 20 == 0) {
					minDist *= 0.85;
				}
			}
			Blob old = blobs.get(b);
			blobs.set(b, new Blob(old.land(), old.speed(), x, z, false));
		}
		// Ring of slow water blobs on the border line
		int ringCount = Math.max(16, p.blobs() * 7 / 4);
		int first = blobs.size();
		double perimeter = 4.0 * (n - 1);
		for (int k = 0; k < ringCount; k++) {
			double t = (k + 0.2 + 0.6 * rng.nextDouble()) / ringCount * perimeter;
			int side = (int) Math.floor(t / (n - 1));
			double u = t - side * (n - 1.0);
			double x = side == 0 ? u : side == 1 ? n - 1 : side == 2 ? n - 1 - u : 0;
			double z = side == 0 ? 0 : side == 1 ? u : side == 2 ? n - 1 : n - 1 - u;
			blobs.add(new Blob(false, 0.3 + rng.nextDouble() * 0.5, x, z, true));
		}
		int band = Math.max(3, (int) Math.round(margin * 0.5));
		bandOwner = new int[n * n];
		Arrays.fill(bandOwner, -1);
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				if (Math.min(Math.min(x, z), Math.min(n - 1 - x, n - 1 - z)) >= band) {
					continue;
				}
				int best = first;
				double bd = Double.MAX_VALUE;
				for (int b = first; b < blobs.size(); b++) {
					double dx = blobs.get(b).x() - x;
					double dz = blobs.get(b).z() - z;
					double d = dx * dx + dz * dz;
					if (d < bd) {
						bd = d;
						best = b;
					}
				}
				bandOwner[z * n + x] = best;
			}
		}
		cost = new float[n * n];
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				double n1 = ValueNoise.fbm(noiseSeed, 1, x / (38 * scale), z / (38 * scale), 3) - 0.5;
				double n2 = ValueNoise.fbm(noiseSeed, 2, x / (11 * scale), z / (11 * scale), 3) - 0.5;
				cost[z * n + x] = (float) Math.max(0.2, 1 + p.irregularity() * (5 * n1 + 3 * n2));
			}
		}
	}

	/** One growth run with the speed of the land blobs multiplied by {@code factor}. */
	Result run(double factor) {
		int cells = n * n;
		int[] owner = new int[cells];
		Arrays.fill(owner, -1);
		Heap heap = new Heap();
		int free = params.blobs();
		for (int b = 0; b < free; b++) {
			Blob blob = blobs.get(b);
			heap.push(0, (int) Math.round(blob.z()) * n + (int) Math.round(blob.x()), b);
		}
		for (int i = 0; i < cells; i++) {
			if (bandOwner[i] >= 0) {
				heap.push(0, i, bandOwner[i]);
			}
		}
		double[] speed = new double[blobs.size()];
		for (int b = 0; b < speed.length; b++) {
			Blob blob = blobs.get(b);
			speed[b] = blob.land() ? blob.speed() * factor : blob.speed();
		}
		while (heap.size > 0) {
			heap.pop();
			int idx = heap.outIndex;
			int b = heap.outBlob;
			double d = heap.outDist;
			if (owner[idx] != -1) {
				continue;
			}
			owner[idx] = b;
			int x = idx % n;
			int z = idx / n;
			double sp = speed[b];
			for (int[] nb : NEIGHBOURS) {
				int nx = x + nb[0];
				int nz = z + nb[1];
				if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
					continue;
				}
				int ni = nz * n + nx;
				if (owner[ni] != -1) {
					continue;
				}
				double step = nb[0] != 0 && nb[1] != 0 ? Math.sqrt(2) : 1;
				heap.push(d + step * cost[ni] / sp, ni, b);
			}
		}
		byte[] land = new byte[cells];
		for (int i = 0; i < cells; i++) {
			land[i] = (byte) (owner[i] >= 0 && blobs.get(owner[i]).land() ? 1 : 0);
		}
		for (int pass = 0; pass < params.smoothPasses(); pass++) {
			land = majority(land);
		}
		int clear = (int) Math.ceil(2 * scale);
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				if (Math.min(Math.min(x, z), Math.min(n - 1 - x, n - 1 - z)) < clear) {
					land[z * n + x] = 0;
				}
			}
		}
		removeSpecks(land);
		fillInlandWater(land);
		int count = 0;
		for (byte v : land) {
			count += v;
		}
		double share = (double) count / cells;
		return new Result(n, land, share, factor, share >= params.minLandShare(), noiseSeed);
	}

	/** Majority filter over a square of radius 2 * scale, with an integral image. */
	private byte[] majority(byte[] land) {
		int r = Math.max(1, (int) Math.round(2 * scale));
		int w = n + 1;
		int[] sum = new int[w * w];
		for (int z = 0; z < n; z++) {
			int row = 0;
			for (int x = 0; x < n; x++) {
				row += land[z * n + x];
				sum[(z + 1) * w + x + 1] = sum[z * w + x + 1] + row;
			}
		}
		byte[] next = new byte[n * n];
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int x0 = Math.max(0, x - r);
				int x1 = Math.min(n - 1, x + r);
				int z0 = Math.max(0, z - r);
				int z1 = Math.min(n - 1, z + r);
				int c = sum[(z1 + 1) * w + x1 + 1] - sum[z0 * w + x1 + 1] - sum[(z1 + 1) * w + x0] + sum[z0 * w + x0];
				int cellsInWindow = (x1 - x0 + 1) * (z1 - z0 + 1);
				next[z * n + x] = (byte) (c * 2 > cellsInWindow ? 1 : 0);
			}
		}
		return next;
	}

	/** Removes connected land of fewer than about 40 prototype cells. */
	private void removeSpecks(byte[] land) {
		int min = (int) Math.round(40 * scale * scale);
		boolean[] seen = new boolean[n * n];
		ArrayDeque<Integer> stack = new ArrayDeque<>();
		List<Integer> cells = new ArrayList<>();
		for (int s = 0; s < n * n; s++) {
			if (land[s] == 0 || seen[s]) {
				continue;
			}
			cells.clear();
			seen[s] = true;
			stack.push(s);
			while (!stack.isEmpty()) {
				int i = stack.pop();
				cells.add(i);
				int x = i % n;
				int z = i / n;
				if (x > 0 && land[i - 1] != 0 && !seen[i - 1]) {
					seen[i - 1] = true;
					stack.push(i - 1);
				}
				if (x < n - 1 && land[i + 1] != 0 && !seen[i + 1]) {
					seen[i + 1] = true;
					stack.push(i + 1);
				}
				if (z > 0 && land[i - n] != 0 && !seen[i - n]) {
					seen[i - n] = true;
					stack.push(i - n);
				}
				if (z < n - 1 && land[i + n] != 0 && !seen[i + n]) {
					seen[i + n] = true;
					stack.push(i + n);
				}
			}
			if (cells.size() < min) {
				for (int i : cells) {
					land[i] = 0;
				}
			}
		}
	}

	/** Water that does not connect to the border becomes land: the polygons of continents have no holes. */
	private void fillInlandWater(byte[] land) {
		boolean[] reached = new boolean[n * n];
		ArrayDeque<Integer> stack = new ArrayDeque<>();
		for (int i = 0; i < n; i++) {
			for (int c : new int[] {i, (n - 1) * n + i, i * n, i * n + n - 1}) {
				if (land[c] == 0 && !reached[c]) {
					reached[c] = true;
					stack.push(c);
				}
			}
		}
		while (!stack.isEmpty()) {
			int i = stack.pop();
			int x = i % n;
			int z = i / n;
			if (x > 0 && land[i - 1] == 0 && !reached[i - 1]) {
				reached[i - 1] = true;
				stack.push(i - 1);
			}
			if (x < n - 1 && land[i + 1] == 0 && !reached[i + 1]) {
				reached[i + 1] = true;
				stack.push(i + 1);
			}
			if (z > 0 && land[i - n] == 0 && !reached[i - n]) {
				reached[i - n] = true;
				stack.push(i - n);
			}
			if (z < n - 1 && land[i + n] == 0 && !reached[i + n]) {
				reached[i + n] = true;
				stack.push(i + n);
			}
		}
		for (int i = 0; i < n * n; i++) {
			if (land[i] == 0 && !reached[i]) {
				land[i] = 1;
			}
		}
	}

	/** Binary min-heap of (distance, cell, blob). */
	private static final class Heap {
		int size;
		double outDist;
		int outIndex;
		int outBlob;
		private double[] dist = new double[1 << 16];
		private int[] index = new int[1 << 16];
		private int[] blob = new int[1 << 16];

		void push(double d, int i, int b) {
			if (size == dist.length) {
				dist = Arrays.copyOf(dist, size * 2);
				index = Arrays.copyOf(index, size * 2);
				blob = Arrays.copyOf(blob, size * 2);
			}
			int k = size++;
			while (k > 0) {
				int parent = (k - 1) >> 1;
				if (dist[parent] <= d) {
					break;
				}
				dist[k] = dist[parent];
				index[k] = index[parent];
				blob[k] = blob[parent];
				k = parent;
			}
			dist[k] = d;
			index[k] = i;
			blob[k] = b;
		}

		void pop() {
			outDist = dist[0];
			outIndex = index[0];
			outBlob = blob[0];
			int last = --size;
			if (last > 0) {
				double d = dist[last];
				int i = index[last];
				int b = blob[last];
				int k = 0;
				while (true) {
					int l = 2 * k + 1;
					if (l >= last) {
						break;
					}
					if (l + 1 < last && dist[l + 1] < dist[l]) {
						l++;
					}
					if (dist[l] >= d) {
						break;
					}
					dist[k] = dist[l];
					index[k] = index[l];
					blob[k] = blob[l];
					k = l;
				}
				dist[k] = d;
				index[k] = i;
				blob[k] = b;
			}
		}
	}
}
