package io.github.sirgodless.plannedworld.planner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Stufe A, Schritt 4: Siedlungsplaetze nach Eignung (eben, nah am Wasser, fruchtbar, maessig hoch), mit Mindestabstand. */
final class SettlementStage {

	private SettlementStage() {
	}

	private static double fertility(String biome) {
		return switch (biome) {
			case "minecraft:plains" -> 1.0;
			case "minecraft:forest" -> 0.8;
			case "minecraft:savanna" -> 0.7;
			case "minecraft:taiga" -> 0.55;
			case "minecraft:jungle" -> 0.5;
			case "minecraft:snowy_plains", "minecraft:desert" -> 0.35;
			case "minecraft:snowy_taiga" -> 0.3;
			case "minecraft:swamp", "minecraft:badlands", "minecraft:dark_forest" -> 0.25;
			case "minecraft:windswept_hills" -> 0.2;
			case "minecraft:beach", "minecraft:snowy_beach" -> 0.1;
			default -> 0.0;
		};
	}

	static List<Plan.Settlement> place(PlanConfig c, float[] h, float[] slope, byte[] flags, byte[] biome, List<String> biomeIds, float[] distToWater) {
		final int n = c.gridSize();
		final double cell = c.cellSizeBlocks();
		final double sea = c.seaLevel();
		int blurRadius = Math.max(1, (int) Math.round(40.0 / cell));
		float[] windowSlope = TerrainStage.boxBlur(slope, n, blurRadius);
		double spacingCells = Math.max(2.0, c.settlementSpacingBlocks() / cell);
		int stride = (int) Math.max(1, Math.floor(spacingCells / 4.0));
		while ((long) (n / stride) * (n / stride) > 400_000L) {
			stride++;
		}

		// Kandidaten
		List<long[]> unused = null;
		int maxCand = (n / stride + 1) * (n / stride + 1);
		long[] keys = new long[maxCand];
		int nc = 0;
		for (int z = stride / 2; z < n; z += stride) {
			for (int x = stride / 2; x < n; x += stride) {
				int i = z * n + x;
				if ((flags[i] & (Plan.FLAG_OCEAN | Plan.FLAG_LAKE | Plan.FLAG_RIVER)) != 0) {
					continue;
				}
				double fert = fertility(biomeIds.get(biome[i] & 0xFF));
				if (fert < 0.2) {
					continue;
				}
				double ws = windowSlope[i];
				if (ws > c.maxSettlementSlope()) {
					continue;
				}
				double flat = Noise.clamp(1.0 - ws / c.maxSettlementSlope(), 0.0, 1.0);
				double water = StrictMath.exp(-distToWater[i] * cell / 150.0);
				double e = h[i] - sea;
				double elev = Noise.smoothstep(2.0, 10.0, e) * (1.0 - Noise.smoothstep(60.0, 110.0, e));
				double score = StrictMath.pow(flat, 1.5) * (0.3 + 0.7 * water) * fert * elev;
				if (score < 0.10) {
					continue;
				}
				keys[nc++] = ((long) (int) (score * 1_000_000.0) << 32) | i;
			}
		}
		keys = Arrays.copyOf(keys, nc);
		Arrays.sort(keys);

		// Gierige Auswahl, beste zuerst, mit Mindestabstand ueber ein Raster
		double bucket = spacingCells;
		int gridDim = (int) Math.ceil(n / bucket) + 1;
		List<Integer>[] buckets = new List[gridDim * gridDim];
		List<int[]> chosen = new ArrayList<>();
		List<Float> scores = new ArrayList<>();
		double spacing2 = spacingCells * spacingCells;
		for (int k = nc - 1; k >= 0; k--) {
			int i = (int) keys[k];
			int x = i % n;
			int z = i / n;
			int bx = (int) (x / bucket);
			int bz = (int) (z / bucket);
			boolean ok = true;
			for (int dz = -1; dz <= 1 && ok; dz++) {
				for (int dx = -1; dx <= 1 && ok; dx++) {
					int gx = bx + dx;
					int gz = bz + dz;
					if (gx < 0 || gz < 0 || gx >= gridDim || gz >= gridDim) {
						continue;
					}
					List<Integer> list = buckets[gz * gridDim + gx];
					if (list == null) {
						continue;
					}
					for (int idx : list) {
						int[] o = chosen.get(idx);
						double ddx = o[0] - x;
						double ddz = o[1] - z;
						if (ddx * ddx + ddz * ddz < spacing2) {
							ok = false;
							break;
						}
					}
				}
			}
			if (!ok) {
				continue;
			}
			int b = bz * gridDim + bx;
			if (buckets[b] == null) {
				buckets[b] = new ArrayList<>();
			}
			buckets[b].add(chosen.size());
			chosen.add(new int[] {x, z, i});
			scores.add((float) ((keys[k] >> 32) / 1_000_000.0));
		}

		// Wichtigkeit nach Rang: oberste 15 % Stadt, naechste 35 % Dorf, Rest Weiler
		int total = chosen.size();
		List<Plan.Settlement> out = new ArrayList<>(total);
		for (int k = 0; k < total; k++) {
			int[] o = chosen.get(k);
			double rank = total <= 1 ? 0.0 : (double) k / total;
			int size = rank < 0.15 ? 3 : (rank < 0.5 ? 2 : 1);
			String type = size == 3 ? "town" : (size == 2 ? "village" : "hamlet");
			out.add(new Plan.Settlement(k, (o[0] + 0.5) * cell, (o[1] + 0.5) * cell, h[o[2]], scores.get(k), size, type));
		}
		return out;
	}
}
