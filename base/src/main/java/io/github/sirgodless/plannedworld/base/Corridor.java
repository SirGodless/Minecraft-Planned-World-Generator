package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Geometry;
import java.util.List;

/**
 * Entlang einer Linie wirkender Streifen. Die Linie wird alle {@link #STEP} Bloecke abgetastet. Jede Zelle
 * bekommt den naechsten Punkt auf der Linie ({@code pos} in Abtastschritten, mit Bruchteil) und ihren Abstand.
 */
final class Corridor {

	static final double STEP = 2.0;

	/** Abgetastete Linie: Punkte und Breite je Punkt. */
	record Samples(double[] x, double[] z, double[] width) {
		int count() {
			return x.length;
		}
	}

	private Corridor() {
	}

	/** Tastet eine Linie in gleichen Abstaenden ab. Die Breite kommt aus dem Attribut {@code width} der Eckpunkte, sonst {@code defaultWidth}. */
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
	 * Sucht fuer jede Zelle im Streifen den naechsten Punkt der Linie. {@code radius[k]} ist die Reichweite am
	 * Abtastpunkt k; zwischen den Punkten gilt das Maximum der beiden Enden. Zellen, die weiter entfernt sind,
	 * fehlen im Ergebnis.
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

	/** Wert eines Feldes entlang der Linie an Position {@code pos}, linear zwischen den Abtastpunkten. */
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

	/** Gleitender Mittelwert ueber +-{@code window} Abtastpunkte. */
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
