package io.github.sirgodless.plannedworld.planner;

/**
 * Formt aus dem Rasterpfad eines Flusses (D8, Treppenlinien mit 45-Grad-Knicken) eine natuerliche Flusslinie:
 * glaetten, gleichmaessig neu abtasten, Breite weich machen und seitlich ausschwingen lassen (Maeander).
 *
 * <p>Maeander sind staerker bei geringem Gefaelle und schwinden zu Anfang und Ende. Die Auslenkung kommt aus einem ortsabhaengigen Rauschfeld,
 * damit sich Fluesse an Zusammenfluessen nicht voneinander entfernen. Ausgelenkte Punkte bleiben auf Land und liegen nicht hoeher als der Wasserspiegel
 * plus wenige Bloecke (der Fluss laeuft nicht bergauf), sonst wird die Auslenkung verkleinert.
 */
final class RiverShaper {

	private RiverShaper() {
	}

	static Plan.River shape(int id, double[] x, double[] z, float[] w, float[] lv, PlanConfig c, float[] filled, byte[] flags, int n, double cell) {
		int len = x.length;
		if (len < 3) {
			return new Plan.River(id, x, z, w, lv);
		}
		// 1. Rasterstufen entfernen: gleitender Mittelwert, Endpunkte bleiben
		double[] sx = x.clone();
		double[] sz = z.clone();
		for (int pass = 0; pass < 3; pass++) {
			double[] tx = sx.clone();
			double[] tz = sz.clone();
			for (int i = 1; i < len - 1; i++) {
				int r = Math.min(2, Math.min(i, len - 1 - i));
				double ax = 0;
				double az = 0;
				for (int k = i - r; k <= i + r; k++) {
					ax += sx[k];
					az += sz[k];
				}
				tx[i] = ax / (2 * r + 1);
				tz[i] = az / (2 * r + 1);
			}
			sx = tx;
			sz = tz;
		}

		// 2. Gleichmaessig neu abtasten
		double[] arc = new double[len];
		for (int i = 1; i < len; i++) {
			arc[i] = arc[i - 1] + Math.hypot(sx[i] - sx[i - 1], sz[i] - sz[i - 1]);
		}
		double total = arc[len - 1];
		if (total <= 0) {
			return new Plan.River(id, x, z, w, lv);
		}
		double step = Math.max(cell * 0.75, 3.0);
		int m = Math.max(3, (int) Math.ceil(total / step) + 1);
		double[] rx = new double[m];
		double[] rz = new double[m];
		double[] rw = new double[m];
		double[] rl = new double[m];
		int seg = 0;
		for (int k = 0; k < m; k++) {
			double t = total * k / (m - 1);
			while (seg < len - 2 && arc[seg + 1] < t) {
				seg++;
			}
			double span = arc[seg + 1] - arc[seg];
			double f = span <= 0 ? 0 : Noise.clamp((t - arc[seg]) / span, 0.0, 1.0);
			rx[k] = sx[seg] + (sx[seg + 1] - sx[seg]) * f;
			rz[k] = sz[seg] + (sz[seg + 1] - sz[seg]) * f;
			rw[k] = w[seg] + (w[seg + 1] - w[seg]) * f;
			rl[k] = lv[seg] + (lv[seg + 1] - lv[seg]) * f;
		}
		double ds = total / (m - 1);

		// 3. Breite weich (kein stufiger Wechsel von Zelle zu Zelle)
		double[] sw = new double[m];
		int wr = Math.max(2, (int) Math.round(3.0 * cell / ds));
		for (int k = 0; k < m; k++) {
			int r = Math.min(wr, Math.min(k, m - 1 - k));
			double a = 0;
			for (int q = k - r; q <= k + r; q++) {
				a += rw[q];
			}
			sw[k] = a / (2 * r + 1);
		}
		// Anfangs- und Endbreite behalten (der Fluss soll an der Muendung zur Breite des Zielflusses passen)
		sw[0] = rw[0];
		sw[m - 1] = rw[m - 1];

		// 4. Maeander
		double amp = c.meanderAmplitudeWidths();
		double[] ox = rx.clone();
		double[] oz = rz.clone();
		if (amp > 0) {
			long seed = Noise.derive(c.seed(), 900);
			int n1 = n - 1;
			for (int k = 1; k < m - 1; k++) {
				double tx = rx[k + 1] - rx[k - 1];
				double tz = rz[k + 1] - rz[k - 1];
				double tl = Math.hypot(tx, tz);
				if (tl == 0) {
					continue;
				}
				double nx = -tz / tl;
				double nz = tx / tl;
				int kk = Math.max(1, (int) Math.round(8.0 * sw[k] / ds));
				int i0 = Math.max(0, k - kk);
				int i1 = Math.min(m - 1, k + kk);
				double dist = (i1 - i0) * ds;
				double grade = dist > 0 ? (rl[i0] - rl[i1]) / dist : 0.0;
				double flat = 1.0 - Noise.smoothstep(0.004, 0.04, grade);
				double taper = Noise.smoothstep(0.0, 1.0, Math.min(k, m - 1 - k) / 5.0);
				double a = Math.min(amp * sw[k] * flat * taper, 6.0 * cell);
				double lambda = Math.max(c.meanderWavelengthWidths() * sw[k], 6.0 * cell);
				double u = Noise.value(seed, rx[k] / lambda, rz[k] / lambda);
				double d = a * u;
				for (double f = 1.0; f >= 0.1; f *= 0.5) {
					double px = rx[k] + nx * d * f;
					double pz = rz[k] + nz * d * f;
					int cx = Math.min(n1, Math.max(0, (int) (px / cell)));
					int cz = Math.min(n1, Math.max(0, (int) (pz / cell)));
					int ci = cz * n + cx;
					boolean wet = (flags[ci] & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) != 0;
					if (!wet && filled[ci] <= rl[k] + 4.0) {
						ox[k] = px;
						oz[k] = pz;
						break;
					}
				}
			}
			// Kleine Restknicke durch das Verkleinern der Auslenkung glaetten
			double[] tx2 = ox.clone();
			double[] tz2 = oz.clone();
			for (int k = 1; k < m - 1; k++) {
				tx2[k] = 0.25 * ox[k - 1] + 0.5 * ox[k] + 0.25 * ox[k + 1];
				tz2[k] = 0.25 * oz[k - 1] + 0.5 * oz[k] + 0.25 * oz[k + 1];
			}
			ox = tx2;
			oz = tz2;
		}

		// Punkte, die beim Glaetten oder Ausschwingen in See oder Meer gerutscht sind (ausser an der Muendung), fallen auf den Rasterpfad zurueck
		if (m > 2) {
			double[] rawArc = new double[len];
			for (int i = 1; i < len; i++) {
				rawArc[i] = rawArc[i - 1] + Math.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
			}
			double rawTotal = rawArc[len - 1];
			int n1 = n - 1;
			for (int k = 1; k < m - 1; k++) {
				if (Math.hypot(ox[k] - ox[m - 1], oz[k] - oz[m - 1]) <= 1.1 * cell) {
					continue;
				}
				int cx = Math.min(n1, Math.max(0, (int) (ox[k] / cell)));
				int cz = Math.min(n1, Math.max(0, (int) (oz[k] / cell)));
				if ((flags[cz * n + cx] & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) == 0) {
					continue;
				}
				double t = rawTotal * k / (m - 1);
				int seg2 = 0;
				while (seg2 < len - 2 && rawArc[seg2 + 1] < t) {
					seg2++;
				}
				double span = rawArc[seg2 + 1] - rawArc[seg2];
				double f = span <= 0 ? 0 : Noise.clamp((t - rawArc[seg2]) / span, 0.0, 1.0);
				ox[k] = x[seg2] + (x[seg2 + 1] - x[seg2]) * f;
				oz[k] = z[seg2] + (z[seg2 + 1] - z[seg2]) * f;
			}
		}

		float[] fw = new float[m];
		float[] fl = new float[m];
		for (int k = 0; k < m; k++) {
			fw[k] = (float) sw[k];
			fl[k] = (float) rl[k];
		}
		return new Plan.River(id, ox, oz, fw, fl);
	}
}
