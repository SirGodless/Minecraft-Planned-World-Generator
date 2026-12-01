package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.planner.ColumnSampler;
import io.github.sirgodless.plannedworld.planner.Plan;
import io.github.sirgodless.plannedworld.planner.PlanConfig;
import io.github.sirgodless.plannedworld.planner.Planner;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Haelt den Plan pro Welt-Seed. Der Plan entsteht einmal (beim ersten {@code createState} des Generators) und wird danach
 * von Generator, Biom-Quelle und Strukturplatzierung nur gelesen.
 *
 * <p>Minecraft-Koordinaten haben den Ursprung in der Mitte der Plan-Welt: Plan-Block = Minecraft-Block + Weltgroesse / 2.
 */
public final class PlanHolder {

	/** Plan, Spaltenabfrage und Chunks mit Siedlungen (Minecraft-Chunkkoordinaten, als long gepackt). */
	public record Entry(Plan plan, ColumnSampler sampler, int offset, Set<Long> settlementChunks, int spawnChunkX, int spawnChunkZ) {
	}

	private static final Map<Key, Entry> CACHE = new ConcurrentHashMap<>();
	private static final Map<Long, Entry> BY_SEED = new ConcurrentHashMap<>();

	private record Key(long seed, int worldSize, int gridSize) {
	}

	private PlanHolder() {
	}

	/** Plan fuer Seed und Groesse, wird bei Bedarf berechnet (blockiert dann einige Sekunden) und danach wiederverwendet. */
	public static Entry obtain(long seed, int worldSize, int gridSize) {
		Entry entry = CACHE.computeIfAbsent(new Key(seed, worldSize, gridSize), k -> build(k));
		BY_SEED.put(seed, entry);
		return entry;
	}

	/** Der zuletzt fuer diesen Seed angeforderte Plan, oder {@code null}. */
	public static Entry forSeed(long seed) {
		return BY_SEED.get(seed);
	}

	private static Entry build(Key key) {
		long start = System.nanoTime();
		Plan plan = Planner.plan(PlanConfig.defaults(key.seed(), key.worldSize()).withGridSize(key.gridSize()));
		int offset = key.worldSize() / 2;
		Set<Long> chunks = new HashSet<>();
		// Spawn: die Siedlung, die der Weltmitte am naechsten liegt (ohne Siedlung die Weltmitte)
		int spawnX = 0;
		int spawnZ = 0;
		double best = Double.MAX_VALUE;
		for (Plan.Settlement s : plan.settlements()) {
			int chunkX = Math.floorDiv((int) Math.floor(s.x()) - offset, 16);
			int chunkZ = Math.floorDiv((int) Math.floor(s.z()) - offset, 16);
			chunks.add(pack(chunkX, chunkZ));
			double d = (double) chunkX * chunkX + (double) chunkZ * chunkZ;
			if (d < best) {
				best = d;
				spawnX = chunkX;
				spawnZ = chunkZ;
			}
		}
		PlannedWorldMod.LOGGER.info("Plan fuer Seed {} (Welt {} Bloecke, Raster {}) berechnet in {} ms: {} Siedlungen, {} Fluesse, Pruefsumme {}",
				key.seed(), key.worldSize(), key.gridSize(), (System.nanoTime() - start) / 1_000_000L, plan.settlements().size(), plan.rivers().size(), plan.checksum());
		return new Entry(plan, new ColumnSampler(plan), offset, Set.copyOf(chunks), spawnX, spawnZ);
	}

	public static long pack(int chunkX, int chunkZ) {
		return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
	}
}
