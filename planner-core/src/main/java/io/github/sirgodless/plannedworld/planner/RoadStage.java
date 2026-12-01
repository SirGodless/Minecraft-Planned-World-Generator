package io.github.sirgodless.plannedworld.planner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Stufe A, Schritt 5: Strassen per Pfadsuche auf einer Kostenflaeche (A*). Fluesse sind passierbar, kosten aber je Block Spannweite extra.
 * Dadurch suchen Strassen schmale Stellen und buendeln sich an wenigen Querungen. Bereits gebaute Strassen sind billiger (Buendelung).
 * Aus jeder Flussquerung entsteht ein Querungsknoten (Furt, einfache oder Bogenbruecke nach Spannweite).
 */
final class RoadStage {

	private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1};
	private static final int[] DZ = {0, 1, 1, 1, 0, -1, -1, -1};
	private static final double[] STEP = {1.0, Math.sqrt(2.0), 1.0, Math.sqrt(2.0), 1.0, Math.sqrt(2.0), 1.0, Math.sqrt(2.0)};

	record Result(List<Plan.Road> roads, List<Plan.Crossing> crossings) {
	}

	/** Hoechstzahl von Abtastpunkten (je eine halbe Zelle) ohne Fluss, die eine Querung noch nicht beenden: ein Streifen am Ufer ist keine zweite Querung. */
	private static final int RUN_GAP = 3;

	private final PlanConfig c;
	private final int n;
	private final double cell;
	private final float[] h;
	private final float[] riverWidth;
	private final float[] terrainMult;
	private final boolean[] hasRoad;
	private final float[] g;
	private final int[] parent;
	private final int[] seenStamp;
	private final int[] closedStamp;
	private final int[] component;
	private final boolean[] water;
	private final float[] extraCost;
	private int stamp;

	private RoadStage(PlanConfig c, float[] h, float[] slope, byte[] flags, byte[] biome, List<String> biomeIds, float[] riverWidth) {
		this.c = c;
		this.n = c.gridSize();
		this.cell = c.cellSizeBlocks();
		this.h = h;
		this.riverWidth = riverWidth;
		int total = n * n;
		this.hasRoad = new boolean[total];
		this.g = new float[total];
		this.parent = new int[total];
		this.seenStamp = new int[total];
		this.closedStamp = new int[total];
		this.terrainMult = new float[total];
		this.component = new int[total];
		this.water = new boolean[total];
		this.extraCost = new float[total];
		for (int i = 0; i < total; i++) {
			water[i] = (flags[i] & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) != 0;
		}
		for (int i = 0; i < total; i++) {
			if ((flags[i] & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE)) != 0 || slope[i] > c.maxRoadGrade()) {
				terrainMult[i] = Float.POSITIVE_INFINITY;
			} else {
				double s = slope[i];
				terrainMult[i] = (float) ((1.0 + 14.0 * s * s) * biomeFactor(biomeIds.get(biome[i] & 0xFF)));
			}
		}
		// Grossflaechige Variation der Kosten (Bodenbeschaffenheit, Bewuchs): Strassen weichen aus und gehen nie schnurgerade, auch auf Ebenen nicht
		final long sRoad = Noise.derive(c.seed(), 60);
		final double cellSize = cell;
		java.util.stream.IntStream.range(0, n).parallel().forEach(z -> {
			for (int x = 0; x < n; x++) {
				int i = z * n + x;
				if (terrainMult[i] != Float.POSITIVE_INFINITY) {
					double v = Noise.fbm(sRoad, (x + 0.5) * cellSize / 260.0, (z + 0.5) * cellSize / 260.0, 3, 0.55);
					terrainMult[i] *= (float) Math.max(0.55, 1.0 + 0.7 * v);
				}
			}
		});
		labelComponents();
	}

	/** Zusammenhangskomponenten der passierbaren Zellen (8er-Nachbarschaft). Strassen zwischen getrennten Teilen gibt es nicht, die Suche bricht sofort ab. */
	private void labelComponents() {
		int total = n * n;
		Arrays.fill(component, -1);
		int[] queue = new int[total];
		int id = 0;
		for (int start = 0; start < total; start++) {
			if (component[start] != -1 || terrainMult[start] == Float.POSITIVE_INFINITY) {
				continue;
			}
			int head = 0;
			int tail = 0;
			queue[tail++] = start;
			component[start] = id;
			while (head < tail) {
				int cur = queue[head++];
				int cx = cur % n;
				int cz = cur / n;
				for (int d = 0; d < 8; d++) {
					int nx = cx + DX[d];
					int nz = cz + DZ[d];
					if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
						continue;
					}
					int ni = nz * n + nx;
					if (component[ni] == -1 && terrainMult[ni] != Float.POSITIVE_INFINITY) {
						component[ni] = id;
						queue[tail++] = ni;
					}
				}
			}
			id++;
		}
	}

	private static double biomeFactor(String id) {
		return switch (id) {
			case "minecraft:jungle", "minecraft:swamp", "minecraft:dark_forest" -> 1.4;
			case "minecraft:windswept_hills", "minecraft:snowy_slopes" -> 1.3;
			case "minecraft:stony_peaks", "minecraft:frozen_peaks" -> 2.0;
			case "minecraft:forest", "minecraft:taiga", "minecraft:snowy_taiga" -> 1.1;
			default -> 1.0;
		};
	}

	static Result build(PlanConfig c, float[] h, float[] slope, byte[] flags, byte[] biome, List<String> biomeIds, float[] riverWidth,
			List<Plan.Settlement> settlements) {
		RoadStage st = new RoadStage(c, h, slope, flags, biome, biomeIds, riverWidth);
		return st.run(settlements);
	}

	private int cellOf(double block) {
		return Math.min(Math.max((int) Math.floor(block / cell), 0), n - 1);
	}

	private Result run(List<Plan.Settlement> settlements) {
		int s = settlements.size();
		List<Plan.Road> roads = new ArrayList<>();
		List<Plan.Crossing> crossings = new ArrayList<>();
		if (s < 2) {
			return new Result(roads, crossings);
		}
		// Kandidatenkanten: die naechsten 5 Nachbarn jeder Siedlung
		int k = Math.min(5, s - 1);
		List<long[]> edges = new ArrayList<>();
		for (int i = 0; i < s; i++) {
			long[] best = new long[k];
			double[] bestD = new double[k];
			Arrays.fill(bestD, Double.MAX_VALUE);
			Arrays.fill(best, -1);
			for (int j = 0; j < s; j++) {
				if (i == j) {
					continue;
				}
				double dx = settlements.get(i).x() - settlements.get(j).x();
				double dz = settlements.get(i).z() - settlements.get(j).z();
				double d = dx * dx + dz * dz;
				for (int m = 0; m < k; m++) {
					if (d < bestD[m] || (d == bestD[m] && j < best[m])) {
						for (int q = k - 1; q > m; q--) {
							bestD[q] = bestD[q - 1];
							best[q] = best[q - 1];
						}
						bestD[m] = d;
						best[m] = j;
						break;
					}
				}
			}
			for (int m = 0; m < k; m++) {
				if (best[m] >= 0) {
					int a = Math.min(i, (int) best[m]);
					int b = Math.max(i, (int) best[m]);
					edges.add(new long[] {(long) (bestD[m] * 16.0) , a, b});
				}
			}
		}
		edges.sort((x, y) -> x[0] != y[0] ? Long.compare(x[0], y[0]) : (x[1] != y[1] ? Long.compare(x[1], y[1]) : Long.compare(x[2], y[2])));
		int[] uf = new int[s];
		for (int i = 0; i < s; i++) {
			uf[i] = i;
		}
		int[] degree = new int[s];
		boolean[][] linked = new boolean[1][];
		java.util.Set<Long> done = new java.util.HashSet<>();
		int roadId = 0;
		int crossingId = 0;
		// Runde 1: Spannbaum ueber die Kandidatenkanten
		for (long[] e : edges) {
			int a = (int) e[1];
			int b = (int) e[2];
			if (!done.add(((long) a << 32) | b)) {
				continue;
			}
			if (find(uf, a) == find(uf, b)) {
				continue;
			}
			int[] path = findPath(settlements.get(a), settlements.get(b));
			if (path == null) {
				continue;
			}
			uf[find(uf, a)] = find(uf, b);
			degree[a]++;
			degree[b]++;
			roadId = addRoad(roads, crossings, settlements, path, a, b, Plan.RoadClass.MAIN, roadId, crossingCounter(crossings));
		}
		// Runde 2: getrennte Teile ueber die naechsten Paare verbinden (hoechstens ein paar Versuche je Teil)
		for (int round = 0; round < 3; round++) {
			boolean progress = false;
			for (int i = 0; i < s; i++) {
				int ri = find(uf, i);
				int bestJ = -1;
				double bestD = Double.MAX_VALUE;
				for (int j = 0; j < s; j++) {
					if (find(uf, j) == ri) {
						continue;
					}
					double dx = settlements.get(i).x() - settlements.get(j).x();
					double dz = settlements.get(i).z() - settlements.get(j).z();
					double d = dx * dx + dz * dz;
					if (d < bestD) {
						bestD = d;
						bestJ = j;
					}
				}
				if (bestJ < 0 || !done.add(((long) Math.min(i, bestJ) << 32) | Math.max(i, bestJ))) {
					continue;
				}
				int[] path = findPath(settlements.get(i), settlements.get(bestJ));
				if (path == null) {
					continue;
				}
				uf[find(uf, i)] = find(uf, bestJ);
				degree[i]++;
				degree[bestJ]++;
				roadId = addRoad(roads, crossings, settlements, path, Math.min(i, bestJ), Math.max(i, bestJ), Plan.RoadClass.MAIN, roadId, crossingCounter(crossings));
				progress = true;
			}
			if (!progress) {
				break;
			}
		}
		// Runde 3: Nebenstrassen zwischen den beiden naechsten Nachbarn, wenn beide noch wenige Strassen haben
		for (long[] e : edges) {
			int a = (int) e[1];
			int b = (int) e[2];
			if (done.contains(((long) a << 32) | b) && find(uf, a) == find(uf, b) && degree[a] < 3 && degree[b] < 3) {
				// schon verbunden ueber das Netz, Direktverbindung nur, wenn nicht bereits eine eigene Strasse a-b existiert
				boolean exists = false;
				for (Plan.Road r : roads) {
					if ((r.from() == a && r.to() == b) || (r.from() == b && r.to() == a)) {
						exists = true;
						break;
					}
				}
				if (exists) {
					continue;
				}
				double dx = settlements.get(a).x() - settlements.get(b).x();
				double dz = settlements.get(a).z() - settlements.get(b).z();
				if (StrictMath.sqrt(dx * dx + dz * dz) > 1.8 * c.settlementSpacingBlocks()) {
					continue;
				}
				int[] path = findPath(settlements.get(a), settlements.get(b));
				if (path == null) {
					continue;
				}
				degree[a]++;
				degree[b]++;
				roadId = addRoad(roads, crossings, settlements, path, a, b, Plan.RoadClass.SECONDARY, roadId, crossingCounter(crossings));
			}
		}
		return new Result(roads, crossings);
	}

	private static int crossingCounter(List<Plan.Crossing> crossings) {
		return crossings.size();
	}

	private static int find(int[] uf, int a) {
		while (uf[a] != a) {
			uf[a] = uf[uf[a]];
			a = uf[a];
		}
		return a;
	}

	/** Fuegt die Strasse hinzu, merkt die Zellen vor und legt Querungsknoten an. */
	private int addRoad(List<Plan.Road> roads, List<Plan.Crossing> crossings, List<Plan.Settlement> settlements, int[] path, int from, int to,
			Plan.RoadClass cls, int roadId, int firstCrossingId) {
		for (int cellIdx : path) {
			hasRoad[cellIdx] = true;
		}
		double[] x = new double[path.length];
		double[] z = new double[path.length];
		for (int i = 0; i < path.length; i++) {
			x[i] = (path[i] % n + 0.5) * cell;
			z[i] = (path[i] / n + 0.5) * cell;
		}
		double[][] simple = simplify(x, z, 0.45 * cell);
		double[][] smooth = simple;
		double[][] once = chaikin(simple[0], simple[1]);
		if (!touchesWater(once)) {
			smooth = once;
			double[][] twice = chaikin(once[0], once[1]);
			if (!touchesWater(twice)) {
				smooth = twice;
			}
		}
		// Fast gerade Strassen bekommen einen sanften Bogen. Die Querungsknoten werden erst aus der fertigen Linie abgeleitet, damit sie zu ihr passen.
		smooth = bendIfStraight(smooth, roadId);
		detectCrossings(crossings, smooth, roadId);
		roads.add(new Plan.Road(roadId, from, to, cls, smooth[0], smooth[1], (float) c.roadWidth()));
		return roadId + 1;
	}

	/**
	 * Eine Strasse, die fast schnurgerade zwischen zwei Doerfern laeuft, bekommt einen sanften Bogen (Hauptbogen plus eine kleinere Welle).
	 * Der Bogen wird auf Wasser geprueft und notfalls verkleinert. Strassen mit Querung bleiben unveraendert, weil deren Querungsknoten an der Linie haengen.
	 */
	private double[][] bendIfStraight(double[][] line, int roadId) {
		double[] x = line[0];
		double[] z = line[1];
		int last = x.length - 1;
		double chord = Math.hypot(x[last] - x[0], z[last] - z[0]);
		if (chord < 12 * cell) {
			return line;
		}
		int baseRuns = countRiverRuns(line);
		double dx = x[last] - x[0];
		double dz = z[last] - z[0];
		double maxDev = 0;
		for (int i = 0; i <= last; i++) {
			maxDev = Math.max(maxDev, Math.abs((x[i] - x[0]) * dz - (z[i] - z[0]) * dx) / chord);
		}
		if (maxDev >= 0.025 * chord) {
			return line;
		}
		long h = Noise.mix(c.seed() ^ Noise.mix(roadId * 0x9E3779B97F4A7C15L + 77L));
		double sign = (h & 1L) == 0 ? 1.0 : -1.0;
		double amp = Math.min(0.06 * chord, 70.0);
		double phase = ((h >>> 8) & 0xFFFF) / 65535.0 * Math.PI;
		double step = Math.max(2.0 * cell, 12.0);
		int m = Math.max(8, (int) Math.ceil(chord / step));
		double nx = -dz / chord;
		double nz = dx / chord;
		// Erst die gewuerfelte Seite, bei Wasser oder zusaetzlicher Querung die andere Seite, jeweils mit kleiner werdendem Bogen
		for (int attempt = 0; attempt < 6; attempt++) {
			double f = Math.pow(0.6, attempt / 2);
			double side = (attempt % 2 == 0) ? sign : -sign;
			double[] ox = new double[m + 1];
			double[] oz = new double[m + 1];
			boolean ok = true;
			for (int k = 0; k <= m && ok; k++) {
				double t = (double) k / m;
				double bow = Math.sin(Math.PI * t) + 0.35 * Math.sin(2.0 * Math.PI * t + phase) * Math.sin(Math.PI * t);
				double d = side * amp * f * bow;
				ox[k] = x[0] + dx * t + nx * d;
				oz[k] = z[0] + dz * t + nz * d;
				if (waterAt(ox[k], oz[k]) || (k > 0 && segmentHitsWater(ox[k - 1], oz[k - 1], ox[k], oz[k]))) {
					ok = false;
				}
			}
			if (ok && countRiverRuns(new double[][] {ox, oz}) == baseRuns) {
				return new double[][] {ox, oz};
			}
		}
		return line;
	}

	private boolean waterAt(double x, double z) {
		return water[cellOf(z) * n + cellOf(x)];
	}

	private boolean touchesWater(double[][] line) {
		double[] x = line[0];
		double[] z = line[1];
		for (int i = 0; i < x.length; i++) {
			if (waterAt(x[i], z[i])) {
				return true;
			}
			if (i + 1 < x.length && segmentHitsWater(x[i], z[i], x[i + 1], z[i + 1])) {
				return true;
			}
		}
		return false;
	}

	/** Pruefen entlang einer Strecke im Abstand einer halben Zelle, ob Wasserzellen beruehrt werden. */
	private boolean segmentHitsWater(double ax, double az, double bx, double bz) {
		double len = Math.hypot(bx - ax, bz - az);
		int steps = (int) Math.ceil(len / (cell * 0.5));
		for (int i = 0; i <= steps; i++) {
			double t = steps == 0 ? 0 : (double) i / steps;
			if (waterAt(ax + (bx - ax) * t, az + (bz - az) * t)) {
				return true;
			}
		}
		return false;
	}

	private boolean riverAt(double px, double pz) {
		return riverWidth[cellOf(pz) * n + cellOf(px)] > 0f;
	}

	/** Anzahl zusammenhaengender Strecken der Linie, die auf Flusszellen liegen (abgetastet im Abstand einer halben Zelle). */
	private int countRiverRuns(double[][] line) {
		int runs = 0;
		int gap = RUN_GAP + 1;
		for (int i = 0; i + 1 < line[0].length; i++) {
			double len = Math.hypot(line[0][i + 1] - line[0][i], line[1][i + 1] - line[1][i]);
			int steps = Math.max(1, (int) Math.ceil(len / (cell * 0.5)));
			for (int sIdx = 0; sIdx <= steps; sIdx++) {
				double t = (double) sIdx / steps;
				if (riverAt(line[0][i] + (line[0][i + 1] - line[0][i]) * t, line[1][i] + (line[1][i + 1] - line[1][i]) * t)) {
					if (gap > RUN_GAP) {
						runs++;
					}
					gap = 0;
				} else {
					gap++;
				}
			}
		}
		return runs;
	}

	/** Querungsknoten aus der fertigen Strassenlinie: jede zusammenhaengende Strecke auf Flusszellen ist eine Querung. */
	private void detectCrossings(List<Plan.Crossing> crossings, double[][] line, int roadId) {
		double[] x = line[0];
		double[] z = line[1];
		// dicht abtasten
		List<double[]> samples = new ArrayList<>();
		for (int i = 0; i + 1 < x.length; i++) {
			double len = Math.hypot(x[i + 1] - x[i], z[i + 1] - z[i]);
			int steps = Math.max(1, (int) Math.ceil(len / (cell * 0.5)));
			for (int sIdx = (i == 0 ? 0 : 1); sIdx <= steps; sIdx++) {
				double t = (double) sIdx / steps;
				samples.add(new double[] {x[i] + (x[i + 1] - x[i]) * t, z[i] + (z[i + 1] - z[i]) * t});
			}
		}
		int i = 0;
		while (i < samples.size()) {
			double[] sp = samples.get(i);
			if (!riverAt(sp[0], sp[1])) {
				i++;
				continue;
			}
			int start = i;
			double maxWidth = 0;
			int lastRiver = i;
			int gap = 0;
			while (i < samples.size() && gap <= RUN_GAP) {
				double[] q = samples.get(i);
				if (riverAt(q[0], q[1])) {
					maxWidth = Math.max(maxWidth, riverWidth[cellOf(q[1]) * n + cellOf(q[0])]);
					lastRiver = i;
					gap = 0;
				} else {
					gap++;
				}
				i++;
			}
			i = lastRiver + 1;
			int end = lastRiver;
			int mid = (start + end) / 2;
			double[] before = samples.get(Math.max(start - 1, 0));
			double[] after = samples.get(Math.min(end + 1, samples.size() - 1));
			double dx = after[0] - before[0];
			double dz = after[1] - before[1];
			double l = Math.hypot(dx, dz);
			if (l == 0) {
				dx = 1;
				dz = 0;
				l = 1;
			}
			double runLength = (end - start + 1) * cell * 0.5;
			double span = Math.max(maxWidth, 0.5 * runLength);
			double[] m = samples.get(mid);
			float deck = Math.max(Math.max(heightAt(before), heightAt(after)), heightAt(m)) + 1.0f;
			Plan.CrossingType type = span <= c.fordMaxSpan() ? Plan.CrossingType.FORD
					: (span <= c.simpleBridgeMaxSpan() ? Plan.CrossingType.SIMPLE_BRIDGE : Plan.CrossingType.ARCH_BRIDGE);
			crossings.add(new Plan.Crossing(crossings.size(), roadId, m[0], m[1], dx / l, dz / l, span, deck, type));
		}
	}

	private float heightAt(double[] p) {
		return h[cellOf(p[1]) * n + cellOf(p[0])];
	}

	// ---- Querungen: Mindestabstand ----

	/**
	 * Plant die Strasse und prueft, ob zwei Querungen naeher als {@code minCrossingDistance} beieinanderliegen (Bruecken hintereinander).
	 * Wenn ja, werden die betroffenen Flusszellen teurer gemacht und neu geplant (hoechstens zwei weitere Versuche). Der beste Pfad gewinnt.
	 * Unvermeidbare Doppelquerungen bleiben, die Suche sucht sie nur zu meiden.
	 */
	private int[] findPath(Plan.Settlement a, Plan.Settlement b) {
		int[] best = null;
		int bestPairs = Integer.MAX_VALUE;
		java.util.List<Integer> touched = new ArrayList<>();
		for (int attempt = 0; attempt < 3; attempt++) {
			int[] path = astar(a, b);
			if (path == null) {
				break;
			}
			java.util.List<int[]> conflicts = closeCrossingRuns(path);
			if (conflicts.size() < bestPairs) {
				bestPairs = conflicts.size();
				best = path;
			}
			if (conflicts.isEmpty()) {
				break;
			}
			float penalty = (float) Math.max(400.0, 3.0 * c.bridgeBaseCost());
			for (int[] run : conflicts) {
				for (int k = run[0]; k <= run[1]; k++) {
					int cellIdx = path[k];
					if (riverWidth[cellIdx] > 0f) {
						extraCost[cellIdx] += penalty;
						touched.add(cellIdx);
					}
				}
			}
		}
		for (int cellIdx : touched) {
			extraCost[cellIdx] = 0f;
		}
		return best;
	}

	/** Laeufe von Flusszellen auf dem Pfad, die weniger als {@code minCrossingDistance} vom vorigen oder naechsten Lauf entfernt liegen. Jeder Eintrag ist {von, bis} als Pfadindizes. */
	private java.util.List<int[]> closeCrossingRuns(int[] path) {
		double minDist = c.minCrossingDistance();
		java.util.List<int[]> runs = new ArrayList<>();
		int i = 0;
		while (i < path.length) {
			if (riverWidth[path[i]] <= 0f) {
				i++;
				continue;
			}
			int start = i;
			int last = i;
			int gap = 0;
			while (i < path.length && gap <= 1) {
				if (riverWidth[path[i]] > 0f) {
					last = i;
					gap = 0;
				} else {
					gap++;
				}
				i++;
			}
			runs.add(new int[] {start, last});
			i = last + 1;
		}
		java.util.List<int[]> conflicts = new ArrayList<>();
		for (int k = 0; k + 1 < runs.size(); k++) {
			int[] r1 = runs.get(k);
			int[] r2 = runs.get(k + 1);
			double between = 0;
			for (int q = r1[1]; q < r2[0]; q++) {
				int ax = path[q] % n;
				int az = path[q] / n;
				int bx = path[q + 1] % n;
				int bz = path[q + 1] / n;
				between += (ax != bx && az != bz ? 1.4142 : 1.0) * cell;
			}
			if (between < minDist) {
				if (conflicts.isEmpty() || conflicts.get(conflicts.size() - 1) != r1) {
					conflicts.add(r1);
				}
				conflicts.add(r2);
			}
		}
		return conflicts;
	}

	// ---- A* ----

	private int[] astar(Plan.Settlement a, Plan.Settlement b) {
		int start = cellOf(a.z()) * n + cellOf(a.x());
		int goal = cellOf(b.z()) * n + cellOf(b.x());
		if (terrainMult[start] == Float.POSITIVE_INFINITY || terrainMult[goal] == Float.POSITIVE_INFINITY || component[start] != component[goal]) {
			return null;
		}
		stamp++;
		LongHeap open = new LongHeap(1 << 14);
		int gx = goal % n;
		int gz = goal / n;
		final double hFactor = 0.35 * cell;
		g[start] = 0f;
		parent[start] = -1;
		seenStamp[start] = stamp;
		open.push(LongHeap.key((float) (hFactor * dist(start % n, start / n, gx, gz)), start));
		final double bridge = c.bridgeCostFactor();
		final double baseCost = c.bridgeBaseCost();
		while (!open.isEmpty()) {
			int cur = LongHeap.index(open.pop());
			if (closedStamp[cur] == stamp) {
				continue;
			}
			closedStamp[cur] = stamp;
			if (cur == goal) {
				break;
			}
			int cx = cur % n;
			int cz = cur / n;
			for (int d = 0; d < 8; d++) {
				int nx = cx + DX[d];
				int nz = cz + DZ[d];
				if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
					continue;
				}
				int ni = nz * n + nx;
				float tm = terrainMult[ni];
				if (tm == Float.POSITIVE_INFINITY || closedStamp[ni] == stamp) {
					continue;
				}
				// Diagonale darf keine gesperrte Ecke schneiden
				if ((d & 1) == 1 && (terrainMult[cz * n + nx] == Float.POSITIVE_INFINITY || terrainMult[nz * n + cx] == Float.POSITIVE_INFINITY)) {
					continue;
				}
				double mult = tm * (hasRoad[ni] ? 0.35 : 1.0);
				double cost = STEP[d] * cell * mult;
				if (riverWidth[ni] > 0f) {
					// Querung: Spannweite kostet extra, dazu ein fester Betrag beim Betreten des Flusses (nicht beim Weiterlaufen im Flussbett)
					cost += bridge * riverWidth[ni] + (riverWidth[cur] > 0f ? 0.0 : baseCost) + extraCost[ni];
				}
				float ng = g[cur] + (float) cost;
				if (seenStamp[ni] != stamp || ng < g[ni]) {
					seenStamp[ni] = stamp;
					g[ni] = ng;
					parent[ni] = cur;
					open.push(LongHeap.key((float) (ng + hFactor * dist(nx, nz, gx, gz)), ni));
				}
			}
		}
		if (closedStamp[goal] != stamp) {
			return null;
		}
		int len = 0;
		for (int cur = goal; cur >= 0; cur = parent[cur]) {
			len++;
		}
		int[] path = new int[len];
		int idx = len;
		for (int cur = goal; cur >= 0; cur = parent[cur]) {
			path[--idx] = cur;
		}
		return path;
	}

	private static double dist(int x0, int z0, int x1, int z1) {
		double dx = x0 - x1;
		double dz = z0 - z1;
		return StrictMath.sqrt(dx * dx + dz * dz);
	}

	// ---- Linie vereinfachen und glaetten ----

	private double[][] simplify(double[] x, double[] z, double tol) {
		int len = x.length;
		if (len < 3) {
			return new double[][] {x, z};
		}
		boolean[] keep = new boolean[len];
		keep[0] = true;
		keep[len - 1] = true;
		int[] stack = new int[len * 2];
		int sp = 0;
		stack[sp++] = 0;
		stack[sp++] = len - 1;
		while (sp > 0) {
			int hi = stack[--sp];
			int lo = stack[--sp];
			double maxD = 0;
			int idx = -1;
			double ax = x[lo];
			double az = z[lo];
			double bx = x[hi];
			double bz = z[hi];
			double dx = bx - ax;
			double dz = bz - az;
			double l2 = dx * dx + dz * dz;
			for (int i = lo + 1; i < hi; i++) {
				double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x[i] - ax) * dx + (z[i] - az) * dz) / l2));
				double px = ax + t * dx - x[i];
				double pz = az + t * dz - z[i];
				double d = StrictMath.sqrt(px * px + pz * pz);
				if (d > maxD) {
					maxD = d;
					idx = i;
				}
			}
			boolean crossesWater = segmentHitsWater(ax, az, bx, bz);
			if (idx >= 0 && (maxD > tol || crossesWater)) {
				keep[idx] = true;
				stack[sp++] = lo;
				stack[sp++] = idx;
				stack[sp++] = idx;
				stack[sp++] = hi;
			}
		}
		int cnt = 0;
		for (boolean kp : keep) {
			if (kp) {
				cnt++;
			}
		}
		double[] ox = new double[cnt];
		double[] oz = new double[cnt];
		int k = 0;
		for (int i = 0; i < len; i++) {
			if (keep[i]) {
				ox[k] = x[i];
				oz[k] = z[i];
				k++;
			}
		}
		return new double[][] {ox, oz};
	}

	private static double[][] chaikin(double[][] line) {
		return chaikin(line[0], line[1]);
	}

	private static double[][] chaikin(double[] x, double[] z) {
		int len = x.length;
		if (len < 3) {
			return new double[][] {x, z};
		}
		int outLen = 2 * len - 2;
		double[] ox = new double[outLen];
		double[] oz = new double[outLen];
		int k = 0;
		ox[k] = x[0];
		oz[k] = z[0];
		k++;
		for (int i = 0; i < len - 1; i++) {
			if (i > 0) {
				ox[k] = 0.75 * x[i] + 0.25 * x[i + 1];
				oz[k] = 0.75 * z[i] + 0.25 * z[i + 1];
				k++;
			}
			if (i < len - 2) {
				ox[k] = 0.25 * x[i] + 0.75 * x[i + 1];
				oz[k] = 0.25 * z[i] + 0.75 * z[i + 1];
				k++;
			}
		}
		ox[k] = x[len - 1];
		oz[k] = z[len - 1];
		return new double[][] {ox, oz};
	}
}
