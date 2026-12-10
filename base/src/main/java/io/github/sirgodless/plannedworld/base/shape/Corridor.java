package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.base.grid.CellMap;
import java.util.List;

/**
 * A strip acting along a line. The line is sampled every {@link #STEP} blocks. Each cell
 * gets the nearest point on the line ({@code pos} in sampling steps, with fraction) and its distance.
 */
final class Corridor {

	static final double STEP = 2.0;

	/** Sampled line: points and width per point. */
	record Samples(double[] x, double[] z, double[] width) {
		int count() {
			return x.length;
		}
	}

	private Corridor() {
	}

	/** Samples a line at equal distances. The width comes from the attribute {@code width} of the vertices, otherwise {@code defaultWidth}. */
	static Samples resample(Geometry.Polyline line, double defaultWidth) {
		List<Geometry.Vertex> v = line.vertices();
		int n = v.size();
		double[] len = new double[n];
		for (int i = 1; i < n; i++) {
			double dx = v.get(i).x() - v.get(i - 1).x();
			double dz = v.get(i).z() - v.get(i - 1).z();
			len[i] = len[i - 1] + Math.sqrt(dx * dx + dz * dz);
		}
		double total = len[n - 1];
		int count = Math.max(2, (int) Math.ceil(total / STEP) + 1);
		double[] x = new double[count];
		double[] z = new double[count];
		double[] w = new double[count];
		int seg = 0;
		for (int k = 0; k < count; k++) {
			double s = k == count - 1 ? total : k * STEP;
			while (seg < n - 2 && len[seg + 1] < s) {
				seg++;
			}
			double span = len[seg + 1] - len[seg];
			double t = span == 0 ? 0 : Math.min(1, Math.max(0, (s - len[seg]) / span));
			Geometry.Vertex a = v.get(seg);
			Geometry.Vertex b = v.get(seg + 1);
			x[k] = a.x() + (b.x() - a.x()) * t;
			z[k] = a.z() + (b.z() - a.z()) * t;
			double wa = a.attributes().getOrDefault("width", defaultWidth);
			double wb = b.attributes().getOrDefault("width", defaultWidth);
			w[k] = wa + (wb - wa) * t;
		}
		return new Samples(x, z, w);
	}

	/**
	 * Finds the nearest point of the line for every cell in the strip. {@code radius[k]} is the reach at
	 * sample point k; between the points the maximum of the two ends applies. Cells that are further away
	 * are missing from the result.
	 */
	static CellMap scan(Samples s, double[] radius) {
		CellMap map = new CellMap();
		int n = s.count();
		for (int k = 0; k + 1 < n; k++) {
			double ax = s.x()[k];
			double az = s.z()[k];
			double bx = s.x()[k + 1];
			double bz = s.z()[k + 1];
			double r = Math.max(radius[k], radius[k + 1]);
			int x0 = (int) Math.floor(Math.min(ax, bx) - r);
			int x1 = (int) Math.floor(Math.max(ax, bx) + r);
			int z0 = (int) Math.floor(Math.min(az, bz) - r);
			int z1 = (int) Math.floor(Math.max(az, bz) + r);
			double dx = bx - ax;
			double dz = bz - az;
			double len2 = dx * dx + dz * dz;
			for (int cz = z0; cz <= z1; cz++) {
				double pz = cz + 0.5;
				for (int cx = x0; cx <= x1; cx++) {
					double px = cx + 0.5;
					double t = len2 == 0 ? 0 : ((px - ax) * dx + (pz - az) * dz) / len2;
					t = Math.min(1, Math.max(0, t));
					double ex = px - (ax + t * dx);
					double ez = pz - (az + t * dz);
					double d = Math.sqrt(ex * ex + ez * ez);
					double reach = radius[k] + (radius[k + 1] - radius[k]) * t;
					if (d <= reach) {
						map.offer(cx, cz, d, k + t);
					}
				}
			}
		}
		return map;
	}

	/** Value of a field along the line at position {@code pos}, linear between the sample points. */
	static double at(double[] values, double pos) {
		int k = (int) Math.floor(pos);
		if (k >= values.length - 1) {
			return values[values.length - 1];
		}
		double t = pos - k;
		return values[k] * (1 - t) + values[k + 1] * t;
	}

	static double smoothstep(double x) {
		double t = Math.min(1, Math.max(0, x));
		return t * t * (3 - 2 * t);
	}

	/** Moving average over +-{@code window} sample points. */
	static double[] smooth(double[] v, int window) {
		double[] out = new double[v.length];
		for (int i = 0; i < v.length; i++) {
			int a = Math.max(0, i - window);
			int b = Math.min(v.length - 1, i + window);
			double sum = 0;
			for (int j = a; j <= b; j++) {
				sum += v[j];
			}
			out[i] = sum / (b - a + 1);
		}
		return out;
	}
}
