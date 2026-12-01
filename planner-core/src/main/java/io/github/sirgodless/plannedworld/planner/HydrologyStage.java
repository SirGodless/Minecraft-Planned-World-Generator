package io.github.sirgodless.plannedworld.planner;

import java.util.ArrayList;
import java.util.List;

/**
 * Stufe A, Schritt 2: Hydrologie. Senken fuellen (Priority-Flood, Barnes 2014), Abfluss, Seen und Fluesse als Linien.
 *
 * <p>Sequentiell und deterministisch: Der Heap sortiert nach Hoehe, bei Gleichstand nach Zellindex.
 */
final class HydrologyStage {

	private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1};
	private static final int[] DZ = {0, 1, 1, 1, 0, -1, -1, -1};

	/** Ergebnis der Hydrologie. */
	static final class Result {
		/** Endgueltige Zielhoehe: gefuellte Senken, bei Seen das Seebett. */
		float[] height;
		/** Hoehe nach dem Fuellen der Senken (Fluesse laufen darauf monoton abwaerts). */
		float[] filled;
		/** Abflussziel jeder Landzelle, -1 bei Meer. */
		int[] receiver;
		/** Einzugsgebiet in Bloecken zum Quadrat, gewichtet mit Niederschlag. */
		float[] flow;
		/** Wasserhoehe von Meer und Seen, sonst NaN. */
		float[] waterLevel;
		byte[] flags;
		/** Flussbreite in Bloecken an Flusszellen (und den Eckzellen, die den Fluss 4-zusammenhaengend machen), sonst 0. */
		float[] riverWidth;
		List<Plan.River> rivers = new ArrayList<>();
		List<Plan.Lake> lakes = new ArrayList<>();
	}

	private HydrologyStage() {
	}

	static Result compute(PlanConfig c, float[] h, float[] precip) {
		final int n = c.gridSize();
		final int total = n * n;
		final double cell = c.cellSizeBlocks();
		final double cellArea = cell * cell;
		final float sea = c.seaLevel();

		boolean[] ocean = new boolean[total];
		for (int i = 0; i < total; i++) {
			ocean[i] = h[i] < sea;
		}

		// 1. Priority-Flood vom Meer her
		float[] filled = h.clone();
		int[] receiver = new int[total];
		java.util.Arrays.fill(receiver, -1);
		int[] order = new int[total];
		int count = 0;
		boolean[] visited = ocean.clone();
		LongHeap heap = new LongHeap(1 << 16);
		boolean anySeed = false;
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int i = z * n + x;
				if (!ocean[i]) {
					continue;
				}
				boolean coast = false;
				for (int d = 0; d < 8 && !coast; d++) {
					int nx = x + DX[d];
					int nz = z + DZ[d];
					if (nx >= 0 && nz >= 0 && nx < n && nz < n && !ocean[nz * n + nx]) {
						coast = true;
					}
				}
				if (coast) {
					heap.push(LongHeap.key(h[i], i));
					anySeed = true;
				}
			}
		}
		if (!anySeed) {
			// Kein Meer: Rand als Abfluss (Notfall, der Terrain-Schritt erzeugt immer Meer am Rand)
			for (int z = 0; z < n; z++) {
				for (int x = 0; x < n; x++) {
					if (x == 0 || z == 0 || x == n - 1 || z == n - 1) {
						int i = z * n + x;
						if (!visited[i]) {
							visited[i] = true;
							heap.push(LongHeap.key(h[i], i));
						}
					}
				}
			}
		}
		while (!heap.isEmpty()) {
			int ci = LongHeap.index(heap.pop());
			float fc = filled[ci];
			int cx = ci % n;
			int cz = ci / n;
			for (int d = 0; d < 8; d++) {
				int nx = cx + DX[d];
				int nz = cz + DZ[d];
				if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
					continue;
				}
				int ni = nz * n + nx;
				if (visited[ni]) {
					continue;
				}
				visited[ni] = true;
				receiver[ni] = ci;
				// Auf Ebenen und in Senken steigt die Hoehe pro Schritt minimal an. Die Neigung haengt leicht vom Zellindex ab, damit Fluesse auf
				// Flaechen nicht entlang gerader Linien laufen (bei Gleichstand wuerde sonst nur der Index entscheiden).
				float fn = h[ni] < fc ? fc + 0.001f * (1f + (Noise.mix(ni) >>> 40 & 0xFFFF) / 65535f) : h[ni];
				filled[ni] = fn;
				order[count++] = ni;
				heap.push(LongHeap.key(fn, ni));
			}
		}

		// 2. Abfluss: Einzugsgebiet gewichtet mit Niederschlag, von den Quellen zur Muendung
		float[] flow = new float[total];
		for (int i = 0; i < total; i++) {
			if (!ocean[i]) {
				flow[i] = (float) (precip[i] * cellArea);
			}
		}
		for (int k = count - 1; k >= 0; k--) {
			int ci = order[k];
			int r = receiver[ci];
			if (r >= 0 && !ocean[r]) {
				flow[r] += flow[ci];
			}
		}

		Result res = new Result();
		res.filled = filled;
		res.receiver = receiver;
		res.flow = flow;

		// 3. Seen: Senken ab Mindesttiefe, zusammenhaengend, ab Mindestflaeche
		// Wassermenge: lakeAmount 0 schaltet Seen ab, kleinere Werte verlangen tiefere und groessere Senken
		final boolean lakesOn = c.lakeAmount() > 0;
		final double lakeScale = lakesOn ? 1.0 / c.lakeAmount() : 1.0;
		final double lakeDepth = c.lakeMinDepth() * lakeScale;
		final double lakeArea = c.lakeMinAreaBlocks2() * lakeScale;
		boolean[] lakeCand = new boolean[total];
		for (int i = 0; i < total; i++) {
			lakeCand[i] = lakesOn && !ocean[i] && filled[i] - h[i] >= lakeDepth;
		}
		float[] waterLevel = new float[total];
		java.util.Arrays.fill(waterLevel, Float.NaN);
		byte[] flags = new byte[total];
		for (int i = 0; i < total; i++) {
			if (ocean[i]) {
				flags[i] |= Plan.FLAG_OCEAN;
				waterLevel[i] = sea;
			}
		}
		int[] label = new int[total];
		java.util.Arrays.fill(label, -1);
		int[] queue = new int[total];
		int lakeId = 0;
		for (int start = 0; start < total; start++) {
			if (!lakeCand[start] || label[start] >= 0) {
				continue;
			}
			int head = 0;
			int tail = 0;
			queue[tail++] = start;
			label[start] = -2;
			float level = filled[start];
			double sx = 0;
			double sz = 0;
			while (head < tail) {
				int ci = queue[head++];
				int cx = ci % n;
				int cz = ci / n;
				level = Math.max(level, filled[ci]);
				sx += cx;
				sz += cz;
				for (int d = 0; d < 8; d += 2) {
					int nx = cx + DX[d];
					int nz = cz + DZ[d];
					if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
						continue;
					}
					int ni = nz * n + nx;
					if (lakeCand[ni] && label[ni] == -1) {
						label[ni] = -2;
						queue[tail++] = ni;
					}
				}
			}
			if (tail * cellArea >= lakeArea) {
				int id = lakeId++;
				for (int k = 0; k < tail; k++) {
					int ci = queue[k];
					label[ci] = id;
					flags[ci] |= Plan.FLAG_LAKE;
					waterLevel[ci] = level;
				}
				res.lakes.add(new Plan.Lake(id, level, tail, (sx / tail + 0.5) * cell, (sz / tail + 0.5) * cell));
			} else {
				for (int k = 0; k < tail; k++) {
					label[queue[k]] = -3;
				}
			}
		}

		// Endgueltige Hoehe: Seebett bleibt, sonst gefuellte Hoehe
		float[] height = new float[total];
		for (int i = 0; i < total; i++) {
			height[i] = ((flags[i] & Plan.FLAG_LAKE) != 0 || ocean[i]) ? h[i] : filled[i];
		}
		res.height = height;

		// 4. Fluesse: Landzellen ohne See mit genug Einzugsgebiet
		final double scale = c.terrainScale();
		// riverDensity 0 schaltet Fluesse ab, groessere Werte geben mehr Fluesse (kleinere Quellflaeche)
		final double sourceArea = c.riverDensity() > 0 ? c.riverSourceAreaBlocks2() * scale * scale / c.riverDensity() : Double.POSITIVE_INFINITY;
		float[] riverWidth = new float[total];
		boolean[] isRiver = new boolean[total];
		for (int i = 0; i < total; i++) {
			if (!ocean[i] && (flags[i] & Plan.FLAG_LAKE) == 0 && flow[i] >= sourceArea) {
				isRiver[i] = true;
				flags[i] |= Plan.FLAG_RIVER;
				double w = c.minRiverWidth() + c.riverWidthPerSqrtKm2() * StrictMath.sqrt(flow[i] / 1e6);
				w = Math.min(w * scale, c.maxRiverWidth() * Math.max(1.0, scale));
				riverWidth[i] = (float) Math.max(w, c.minRiverWidth());
			}
		}
		// 4-zusammenhaengend machen: bei diagonalem Abfluss die niedrigere der beiden Eckzellen mitnehmen
		for (int i = 0; i < total; i++) {
			if (!isRiver[i]) {
				continue;
			}
			int r = receiver[i];
			if (r < 0) {
				continue;
			}
			int cx = i % n;
			int cz = i / n;
			int rx = r % n;
			int rz = r / n;
			if (cx != rx && cz != rz) {
				int a = cz * n + rx;
				int b = rz * n + cx;
				int pick = filled[a] <= filled[b] ? a : b;
				if (!ocean[pick] && (flags[pick] & Plan.FLAG_LAKE) == 0 && riverWidth[pick] == 0f) {
					riverWidth[pick] = riverWidth[i];
				}
			}
		}
		res.riverWidth = riverWidth;
		res.waterLevel = waterLevel;
		res.flags = flags;
		extractRivers(res, isRiver, c, cell, ocean);
		return res;
	}

	/** Rohkette eines Flusses: Zellpfad vom Quellende zur Muendung. */
	private record Chain(double[] x, double[] z, float[] w, float[] lv, int[] cells, int target) {
	}

	/**
	 * Fluesse als Linien: Zellpfade sammeln, jeden formen (glaetten, abtasten, Maeander), Zufluesse an der Linie ihres Zielflusses einrasten lassen
	 * und danach die Flussraster (Flag, Breite) aus den geformten Linien ableiten. Die geformten Linien sind die einzige Quelle fuer alles Spaetere
	 * (Wassernaehe, Siedlungen, Strassen und Querungen).
	 */
	private static void extractRivers(Result res, boolean[] isRiver, PlanConfig c, double cell, boolean[] ocean) {
		int n = c.gridSize();
		int total = n * n;
		int[] donors = new int[total];
		for (int i = 0; i < total; i++) {
			if (isRiver[i]) {
				int r = res.receiver[i];
				if (r >= 0 && isRiver[r]) {
					donors[r]++;
				}
			}
		}
		boolean[] seen = new boolean[total];
		int[] owner = new int[total];
		java.util.Arrays.fill(owner, -1);
		List<Chain> chains = new ArrayList<>();
		int[] chain = new int[total];
		for (int head = 0; head < total; head++) {
			if (!isRiver[head] || donors[head] != 0 || seen[head]) {
				continue;
			}
			int len = 0;
			int cur = head;
			int target = -1;
			while (true) {
				chain[len++] = cur;
				seen[cur] = true;
				int next = res.receiver[cur];
				if (next < 0) {
					break;
				}
				if (!isRiver[next]) {
					chain[len++] = next;
					break;
				}
				if (seen[next]) {
					chain[len++] = next;
					target = owner[next];
					break;
				}
				cur = next;
			}
			if (len < 2) {
				continue;
			}
			int id = chains.size();
			double[] x = new double[len];
			double[] z = new double[len];
			float[] w = new float[len];
			float[] lv = new float[len];
			int[] cells = java.util.Arrays.copyOf(chain, len);
			for (int k = 0; k < len; k++) {
				int ci = chain[k];
				if (isRiver[ci] && owner[ci] < 0) {
					owner[ci] = id;
				}
				x[k] = (ci % n + 0.5) * cell;
				z[k] = (ci / n + 0.5) * cell;
				w[k] = isRiver[ci] ? res.riverWidth[ci] : (k > 0 ? w[k - 1] : 0f);
				lv[k] = ocean[ci] ? c.seaLevel() : res.filled[ci];
			}
			chains.add(new Chain(x, z, w, lv, cells, target));
		}

		// formen
		for (int id = 0; id < chains.size(); id++) {
			Chain ch = chains.get(id);
			res.rivers.add(RiverShaper.shape(id, ch.x(), ch.z(), ch.w(), ch.lv(), c, res.filled, res.flags, n, cell));
		}

		// Zufluesse an der Linie ihres Zielflusses einrasten lassen
		for (int id = 0; id < chains.size(); id++) {
			int target = chains.get(id).target();
			if (target < 0 || target >= res.rivers.size() || target == id) {
				continue;
			}
			Plan.River r = res.rivers.get(id);
			Plan.River t = res.rivers.get(target);
			int last = r.x().length - 1;
			double bestD = Double.MAX_VALUE;
			double bx = r.x()[last];
			double bz = r.z()[last];
			float bw = r.width()[last];
			float bl = r.waterLevel()[last];
			for (int i = 0; i + 1 < t.x().length; i++) {
				double ax = t.x()[i];
				double az = t.z()[i];
				double dx = t.x()[i + 1] - ax;
				double dz = t.z()[i + 1] - az;
				double l2 = dx * dx + dz * dz;
				double f = l2 == 0 ? 0 : Noise.clamp(((r.x()[last] - ax) * dx + (r.z()[last] - az) * dz) / l2, 0.0, 1.0);
				double px = ax + f * dx;
				double pz = az + f * dz;
				double d = (px - r.x()[last]) * (px - r.x()[last]) + (pz - r.z()[last]) * (pz - r.z()[last]);
				if (d < bestD) {
					bestD = d;
					bx = px;
					bz = pz;
					bw = (float) (t.width()[i] + f * (t.width()[i + 1] - t.width()[i]));
					bl = (float) (t.waterLevel()[i] + f * (t.waterLevel()[i + 1] - t.waterLevel()[i]));
				}
			}
			r.x()[last] = bx;
			r.z()[last] = bz;
			r.width()[last] = bw;
			// der Zufluss muss abwaerts muenden: Wasserhoehe nie ueber dem vorherigen Punkt
			r.waterLevel()[last] = Math.min(r.waterLevel()[last - 1], bl);
		}

		// Raster aus den geformten Linien
		for (int i = 0; i < total; i++) {
			res.flags[i] &= ~Plan.FLAG_RIVER;
			res.riverWidth[i] = 0f;
		}
		for (Plan.River r : res.rivers) {
			int prevX = -1;
			int prevZ = -1;
			for (int i = 0; i + 1 < r.x().length; i++) {
				double len = Math.hypot(r.x()[i + 1] - r.x()[i], r.z()[i + 1] - r.z()[i]);
				int steps = Math.max(1, (int) Math.ceil(len / (cell * 0.5)));
				for (int s = 0; s <= steps; s++) {
					double t = (double) s / steps;
					double px = r.x()[i] + (r.x()[i + 1] - r.x()[i]) * t;
					double pz = r.z()[i] + (r.z()[i + 1] - r.z()[i]) * t;
					float w = (float) (r.width()[i] + (r.width()[i + 1] - r.width()[i]) * t);
					int cx = Math.min(n - 1, Math.max(0, (int) (px / cell)));
					int cz = Math.min(n - 1, Math.max(0, (int) (pz / cell)));
					if (prevX >= 0 && prevX != cx && prevZ != cz) {
						markRiver(res, prevX, cz, n, w);
					}
					markRiver(res, cx, cz, n, w);
					prevX = cx;
					prevZ = cz;
				}
			}
		}
	}

	private static void markRiver(Result res, int cx, int cz, int n, float width) {
		int i = cz * n + cx;
		if ((res.flags[i] & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) != 0) {
			return;
		}
		res.flags[i] |= Plan.FLAG_RIVER;
		res.riverWidth[i] = Math.max(res.riverWidth[i], width);
	}
}
