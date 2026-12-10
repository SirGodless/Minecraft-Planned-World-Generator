package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.GeometryMath;
import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.math.ValueNoise;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Outlines of the land of a {@link ContinentLayout.Result}: the contour of the (blurred) mask is traced with marching
 * squares, given detail by a small seeded displacement and simplified with the Douglas-Peucker method. Coordinates are
 * world blocks. Loops that run the other way round are holes of the land and are dropped (the layout has no inland water).
 */
final class MaskOutline {

	private static final double LEVEL = 0.5;

	private MaskOutline() {
	}

	/** Closed ring of points {@code (x[i], z[i])}; the last point connects to the first. */
	record Ring(double[] x, double[] z) {
		int size() {
			return x.length;
		}

		/** The ring as a polygon of the plan. */
		Geometry.Polygon toPolygon() {
			List<Geometry.PointGeom> points = new ArrayList<>(x.length);
			for (int k = 0; k < x.length; k++) {
				points.add(new Geometry.PointGeom(x[k], z[k]));
			}
			return new Geometry.Polygon(points);
		}

		/** Unsigned area in square blocks. */
		double area() {
			return Math.abs(signedArea(x, z));
		}
	}

	static double signedArea(double[] x, double[] z) {
		double a = 0;
		for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
			a += x[j] * z[i] - x[i] * z[j];
		}
		return a / 2;
	}

	/** Raw contour loops of the land (inside on the left), one per piece of land, with the vertices of the marching squares. */
	static List<Ring> trace(ContinentLayout.Result r, long worldSize) {
		return trace(r.n(), r.land(), -worldSize / 2.0, -worldSize / 2.0, (double) worldSize / r.n());
	}

	/**
	 * Contour loops of a mask on a square grid of {@code n x n} cells. Cell {@code (i, j)} has its centre at
	 * {@code (originX + (i + 0.5) * cell, originZ + (j + 0.5) * cell)}.
	 */
	static List<Ring> trace(int n, byte[] land, double originX, double originZ, double cell) {
		// 3 x 3 average of the mask: the contour at 0.5 is smooth below the cell size; one-cell necks and specks fall away
		float[] s = new float[n * n];
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int sum = 0;
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						int px = x + dx;
						int pz = z + dz;
						if (px >= 0 && pz >= 0 && px < n && pz < n) {
							sum += land[pz * n + px];
						}
					}
				}
				s[z * n + x] = sum / 9f;
			}
		}
		Map<Long, Long> next = new HashMap<>();
		Map<Long, double[]> points = new HashMap<>();
		long[] keys = new long[4];
		double[][] pos = new double[4][];
		boolean[] entry = new boolean[4];
		for (int j = 0; j < n - 1; j++) {
			for (int i = 0; i < n - 1; i++) {
				float va = s[j * n + i];
				float vb = s[j * n + i + 1];
				float vc = s[(j + 1) * n + i + 1];
				float vd = s[(j + 1) * n + i];
				boolean ia = va >= LEVEL;
				boolean ib = vb >= LEVEL;
				boolean ic = vc >= LEVEL;
				boolean id = vd >= LEVEL;
				if (ia == ib && ib == ic && ic == id) {
					continue;
				}
				// edges in order T (a to b), R (b to c), B (c to d), L (d to a)
				int m = 0;
				double xa = originX + (i + 0.5) * cell;
				double xb = xa + cell;
				double za = originZ + (j + 0.5) * cell;
				double zb = za + cell;
				if (ia != ib) {
					keys[m] = 2L * (j * (long) n + i);
					pos[m] = new double[] {xa + (LEVEL - va) / (vb - va) * cell, za};
					entry[m++] = ib;
				}
				if (ib != ic) {
					keys[m] = 2L * (j * (long) n + i + 1) + 1;
					pos[m] = new double[] {xb, za + (LEVEL - vb) / (vc - vb) * cell};
					entry[m++] = ic;
				}
				if (ic != id) {
					keys[m] = 2L * ((j + 1) * (long) n + i);
					pos[m] = new double[] {xb + (LEVEL - vc) / (vd - vc) * -cell, zb};
					entry[m++] = id;
				}
				if (id != ia) {
					keys[m] = 2L * (j * (long) n + i) + 1;
					pos[m] = new double[] {xa, zb + (LEVEL - vd) / (va - vd) * -cell};
					entry[m++] = ia;
				}
				boolean joined = m == 4 && (va + vb + vc + vd) / 4 >= LEVEL;
				for (int q = 0; q < m; q++) {
					if (!entry[q]) {
						continue;
					}
					int partner = joined ? (q + m - 1) % m : (q + 1) % m;
					points.put(keys[q], pos[q]);
					points.put(keys[partner], pos[partner]);
					next.put(keys[q], keys[partner]);
				}
			}
		}
		List<Ring> rings = new ArrayList<>();
		Set<Long> done = new HashSet<>();
		List<Long> starts = new ArrayList<>(next.keySet());
		starts.sort(Long::compare);
		for (long start : starts) {
			if (done.contains(start)) {
				continue;
			}
			List<double[]> loop = new ArrayList<>();
			long k = start;
			boolean closed = false;
			while (done.add(k)) {
				loop.add(points.get(k));
				Long nk = next.get(k);
				if (nk == null) {
					break;
				}
				k = nk;
				if (k == start) {
					closed = true;
					break;
				}
			}
			if (!closed || loop.size() < 3) {
				continue;
			}
			double[] x = new double[loop.size()];
			double[] z = new double[loop.size()];
			for (int q = 0; q < x.length; q++) {
				x[q] = loop.get(q)[0];
				z[q] = loop.get(q)[1];
			}
			// inside on the left means a negative area in these coordinates; the other way round is a hole
			if (signedArea(x, z) < -cell * cell) {
				rings.add(new Ring(x, z));
			}
		}
		return rings;
	}

	/**
	 * Detail and simplification of a raw loop. {@code detail} is the amplitude of the displacement in cells (0 for none),
	 * {@code tolerance} the largest deviation of the simplified ring from the displaced one, in cells. The first vertex of the
	 * result is the one with the smallest z (then x), so that the anchor of the polygon is stable. Coordinates are rounded to
	 * 0.1 blocks. Returns {@code null} if fewer than three vertices remain.
	 */
	static Ring finish(Ring raw, double cell, long noiseSeed, double detail, double tolerance) {
		int n = raw.size();
		double[] x = new double[n];
		double[] z = new double[n];
		for (int i = 0; i < n; i++) {
			double tx = raw.x()[(i + 1) % n] - raw.x()[(i + n - 1) % n];
			double tz = raw.z()[(i + 1) % n] - raw.z()[(i + n - 1) % n];
			double len = Math.sqrt(tx * tx + tz * tz);
			double off = 0;
			if (detail > 0 && len > 0) {
				double px = raw.x()[i];
				double pz = raw.z()[i];
				double coarse = (ValueNoise.fbm(noiseSeed, 3, px / (cell * 6), pz / (cell * 6), 3) - 0.5) * 2;
				double fine = (ValueNoise.fbm(noiseSeed, 4, px / (cell * 1.5), pz / (cell * 1.5), 2) - 0.5) * 2;
				off = detail * cell * (0.6 * coarse + 0.4 * fine);
			}
			x[i] = raw.x()[i] + (len > 0 ? tz / len * off : 0);
			z[i] = raw.z()[i] + (len > 0 ? -tx / len * off : 0);
		}
		boolean[] keep = simplify(x, z, tolerance * cell);
		List<double[]> out = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			if (keep[i]) {
				double rx = Math.round(x[i] * 10) / 10.0;
				double rz = Math.round(z[i] * 10) / 10.0;
				if (!out.isEmpty() && out.get(out.size() - 1)[0] == rx && out.get(out.size() - 1)[1] == rz) {
					continue;
				}
				out.add(new double[] {rx, rz});
			}
		}
		if (out.size() > 1 && out.get(0)[0] == out.get(out.size() - 1)[0] && out.get(0)[1] == out.get(out.size() - 1)[1]) {
			out.remove(out.size() - 1);
		}
		if (out.size() < 3) {
			return null;
		}
		int first = 0;
		for (int i = 1; i < out.size(); i++) {
			double[] a = out.get(i);
			double[] b = out.get(first);
			if (a[1] < b[1] || (a[1] == b[1] && a[0] < b[0])) {
				first = i;
			}
		}
		double[] rx = new double[out.size()];
		double[] rz = new double[out.size()];
		for (int i = 0; i < rx.length; i++) {
			double[] p = out.get((first + i) % out.size());
			rx[i] = p[0];
			rz[i] = p[1];
		}
		return new Ring(rx, rz);
	}

	/** Douglas-Peucker for a closed ring: split at point 0 and the point farthest from it. */
	private static boolean[] simplify(double[] x, double[] z, double tol) {
		int n = x.length;
		boolean[] keep = new boolean[n];
		keep[0] = true;
		int far = 0;
		double best = -1;
		for (int i = 1; i < n; i++) {
			double d = (x[i] - x[0]) * (x[i] - x[0]) + (z[i] - z[0]) * (z[i] - z[0]);
			if (d > best) {
				best = d;
				far = i;
			}
		}
		keep[far] = true;
		simplifyRange(x, z, 0, far, tol, keep);
		simplifyRange(x, z, far, n, tol, keep); // runs to n, which stands for point 0
		return keep;
	}

	private static void simplifyRange(double[] x, double[] z, int from, int to, double tol, boolean[] keep) {
		int n = x.length;
		List<int[]> stack = new ArrayList<>();
		stack.add(new int[] {from, to});
		while (!stack.isEmpty()) {
			int[] range = stack.remove(stack.size() - 1);
			int a = range[0];
			int b = range[1];
			if (b - a < 2) {
				continue;
			}
			double ax = x[a];
			double az = z[a];
			double bx = x[b % n];
			double bz = z[b % n];
			double dx = bx - ax;
			double dz = bz - az;
			double len2 = dx * dx + dz * dz;
			int split = -1;
			double worst = tol;
			for (int i = a + 1; i < b; i++) {
				double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x[i] - ax) * dx + (z[i] - az) * dz) / len2));
				double ex = x[i] - (ax + t * dx);
				double ez = z[i] - (az + t * dz);
				double d = Math.sqrt(ex * ex + ez * ez);
				if (d > worst) {
					worst = d;
					split = i;
				}
			}
			if (split >= 0) {
				keep[split] = true;
				stack.add(new int[] {a, split});
				stack.add(new int[] {split, b});
			}
		}
	}

	/**
	 * The first outline of the ladder ({detail, tolerance} steps, see {@link #finish}) that is a ring without
	 * self-intersection, otherwise {@code null}.
	 */
	static Ring validRing(Ring raw, double cell, long noiseSeed, double[][] ladder) {
		for (double[] step : ladder) {
			Ring ring = finish(raw, cell, noiseSeed, step[0], step[1]);
			if (ring != null && !GeometryMath.selfIntersects(ring.toPolygon())) {
				return ring;
			}
		}
		return null;
	}
}
