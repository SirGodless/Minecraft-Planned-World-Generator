package io.github.sirgodless.plannedworld.spike;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.planner.HeightRaster;
import io.github.sirgodless.plannedworld.worldgen.PlanHolder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.BlockState;

/**
 * SPIKE-Hilfe, nur aktiv mit {@code -Pspike} (Systemeigenschaft {@code plannedworld.spike.selftest}).
 * Erzeugt Chunks, vergleicht die tatsaechliche Oberflaeche mit der Planhoehe und beendet den Server.
 * Wird vor dem ersten Release entfernt oder in echte GameTests umgebaut.
 *
 * <p>Gemessen wird zweimal: auf der Stufe TERRAIN (Dichte, Oberflaeche und Carver; in 26.x eine Stufe) und auf FULL.
 */
public final class SpikeSelfTest {

	private static final String PROPERTY = "plannedworld.spike.selftest";
	/** Chunks pro Seite, um den Ursprung herum. */
	private static final int CHUNK_RADIUS = 8;

	private SpikeSelfTest() {
	}

	public static void register() {
		if (!Boolean.getBoolean(PROPERTY)) {
			return;
		}
		// In einem eigenen Thread: Ein Test im Server-Tick wuerde den Watchdog ausloesen (60 Sekunden pro Tick).
		ServerLifecycleEvents.SERVER_STARTED.register(server -> new Thread(() -> run(server), "spike-selftest").start());
	}

	private record Stats(int columns, int within1, int within2, int worst, double mean) {
	}

	private static void run(MinecraftServer server) {
		try {
			ServerLevel level = server.overworld();
			PlannedWorldMod.LOGGER.info("[spike] Start: Welt-Hoehenbereich {}..{}", level.getMinY(), level.getMaxY());

			timingReport(level);
			if (Boolean.getBoolean("plannedworld.spike.timingonly")) {
				return;
			}

			Stats terrain = measure(level, ChunkStatus.TERRAIN, "TERRAIN");
			PlannedWorldMod.LOGGER.info("[spike] TERRAIN (Dichte+Oberflaeche+Carver): Spalten={}, |d|<=1: {}, <=2: {}, schlimmste: {}, Mittel: {}",
					terrain.columns, terrain.within1, terrain.within2, terrain.worst, terrain.mean);

			Stats full = measure(level, ChunkStatus.FULL, "FULL");
			PlannedWorldMod.LOGGER.info("[spike] FULL (mit Features):                Spalten={}, |d|<=1: {}, <=2: {}, schlimmste: {}, Mittel: {}",
					full.columns, full.within1, full.within2, full.worst, full.mean);

			waterReport(level);
			biomeReport(level);
			structureReport(level);

			double share = terrain.within1 / (double) terrain.columns;
			PlannedWorldMod.LOGGER.info("[spike] ERGEBNIS: {} ({}% der Spalten auf TERRAIN innerhalb von 1 Block der Planhoehe)",
					share >= 0.97 ? "OK" : "ABWEICHUNG", Math.round(share * 1000) / 10.0);
		} catch (Throwable t) {
			PlannedWorldMod.LOGGER.error("[spike] Selbsttest fehlgeschlagen", t);
		} finally {
			server.halt(false);
		}
	}

	/**
	 * Spike 3: Folgt das Wasser dem Wasserplan ({@link SpikeWaterPlan})? Gemessen am fertigen Chunk (FULL).
	 */
	private static void waterReport(ServerLevel level) {
		HeightRaster raster = PlanHolder.raster();
		int sea = level.getSeaLevel();
		int lakeCols = 0;
		int lakeWaterTop = 0;
		int lakeWaterAbove = 0;
		int dryCols = 0;
		int dryWithWater = 0;
		int seaBasins = 0;
		int seaBasinsWithWater = 0;
		int highSeaCols = 0;
		int highSeaWithWaterAboveSea = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int cx = -CHUNK_RADIUS; cx < CHUNK_RADIUS; cx++) {
			for (int cz = -CHUNK_RADIUS; cz < CHUNK_RADIUS; cz++) {
				level.getChunk(cx, cz);
				for (int dx = 0; dx < 16; dx += 3) {
					for (int dz = 0; dz < 16; dz += 3) {
						int x = cx * 16 + dx;
						int z = cz * 16 + dz;
						float h = raster.sample(x, z);
						switch (SpikeWaterPlan.regionOf(x, z)) {
							case LAKE -> {
								int top = SpikeWaterPlan.LAKE_LEVEL - 1;
								if (h < top - 2) {
									lakeCols++;
									if (isWater(level, pos.set(x, top, z))) {
										lakeWaterTop++;
									}
									if (isWater(level, pos.set(x, top + 1, z))) {
										lakeWaterAbove++;
									}
								}
							}
							case DRY -> {
								if (h < sea - 3) {
									dryCols++;
									if (isWater(level, pos.set(x, sea - 1, z)) || isWater(level, pos.set(x, (int) Math.ceil(h) + 1, z))) {
										dryWithWater++;
									}
								}
							}
							case SEA -> {
								if (h < sea - 3) {
									seaBasins++;
									if (isWater(level, pos.set(x, sea - 1, z))) {
										seaBasinsWithWater++;
									}
								} else if (h > sea + 3) {
									highSeaCols++;
									if (isWater(level, pos.set(x, sea, z))) {
										highSeaWithWaterAboveSea++;
									}
								}
							}
						}
					}
				}
			}
		}
		PlannedWorldMod.LOGGER.info("[spike] WASSER See (Stand {}): Spalten mit Gelaende < {}: {}, Wasser oben (y={}): {}, Wasser darueber (y={}, soll 0): {}",
				SpikeWaterPlan.LAKE_LEVEL, SpikeWaterPlan.LAKE_LEVEL - 3, lakeCols, SpikeWaterPlan.LAKE_LEVEL - 1, lakeWaterTop,
				SpikeWaterPlan.LAKE_LEVEL, lakeWaterAbove);
		PlannedWorldMod.LOGGER.info("[spike] WASSER Trocken: Senken (Plan < {}): {}, davon mit Wasser (soll 0): {}", sea - 3, dryCols, dryWithWater);
		PlannedWorldMod.LOGGER.info("[spike] WASSER Meer (Vanilla): Senken: {}, davon mit Wasser: {}; Huegel (Plan > {}): {}, davon Wasser bei y={}: {}",
				seaBasins, seaBasinsWithWater, sea + 3, highSeaCols, sea, highSeaWithWaterAboveSea);
	}

	/**
	 * Spike 4: Stehen Vanilla-Doerfer genau an den Planknoten, mit der Ausrichtung des Plans, und sonst nirgends?
	 */
	private static void structureReport(ServerLevel level) {
		List<int[]> positions = findVillageBiomePositions(level, 14);
		PlannedWorldMod.LOGGER.info("[spike] DOERFER Dorf-Biome gefunden an {} von 14 gewuenschten Positionen", positions.size());
		SpikeSettlementPlan.setNodes(positions);
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		int villagesAtNodes = 0;
		int villagesElsewhere = 0;
		int rotationMatches = 0;
		Set<Long> nodeChunksWithVillage = new HashSet<>();
		StringBuilder found = new StringBuilder();
		Set<Long> visited = new HashSet<>();
		for (SpikeSettlementPlan.Node node : SpikeSettlementPlan.nodes()) {
			for (int cx = node.chunkX() - 2; cx <= node.chunkX() + 2; cx++) {
				for (int cz = node.chunkZ() - 2; cz <= node.chunkZ() + 2; cz++) {
					if (!visited.add(ChunkPos.pack(cx, cz))) {
						continue;
					}
				for (var entry : level.getChunk(cx, cz).getAllStarts().entrySet()) {
					StructureStart start = entry.getValue();
					Structure structure = entry.getKey();
					Identifier id = structures.getKey(structure);
					if (!start.isValid() || id == null || !id.getPath().startsWith("village_")) {
						continue;
					}
					ChunkPos sp = start.getChunkPos();
					Optional<Rotation> planned = SpikeSettlementPlan.rotationForChunk(sp.x(), sp.z());
					if (planned.isPresent()) {
						villagesAtNodes++;
						nodeChunksWithVillage.add(ChunkPos.pack(sp.x(), sp.z()));
						boolean match = start.getPieces().get(0) instanceof PoolElementStructurePiece p && p.getRotation() == planned.get();
						if (match) {
							rotationMatches++;
						}
						found.append(String.format(" [%s @ Chunk %d,%d Plan=%s %s]", id.getPath(), sp.x(), sp.z(), planned.get(), match ? "ok" : "ABWEICHUNG"));
					} else {
						villagesElsewhere++;
					}
				}
				}
			}
		}
		int nodes = SpikeSettlementPlan.nodes().size();
		PlannedWorldMod.LOGGER.info("[spike] DOERFER Knoten: {}, Doerfer an Knoten: {}, davon Ausrichtung wie im Plan: {}, Doerfer anderswo (soll 0): {}",
				nodes, villagesAtNodes, rotationMatches, villagesElsewhere);
		PlannedWorldMod.LOGGER.info("[spike] DOERFER Treffer:{}", found);
		for (SpikeSettlementPlan.Node n : SpikeSettlementPlan.nodes()) {
			if (!nodeChunksWithVillage.contains(ChunkPos.pack(n.chunkX(), n.chunkZ()))) {
				StringBuilder starts = new StringBuilder();
				for (var e : level.getChunk(n.chunkX(), n.chunkZ()).getAllStarts().entrySet()) {
					Identifier sid = structures.getKey(e.getKey());
					starts.append(" ").append(sid == null ? "?" : sid.getPath()).append(e.getValue().isValid() ? "(gueltig)" : "(ungueltig)");
				}
				PlannedWorldMod.LOGGER.info("[spike] DOERFER ohne Dorf: Starts im Knotenchunk:{}", starts.length() == 0 ? " keine" : starts);
				int planY = (int) Math.ceil(PlanHolder.raster().sample(n.x(), n.z()));
				PlannedWorldMod.LOGGER.info("[spike] DOERFER ohne Dorf: Knoten ({}, {}) Biom bei y=70: {}, Planhoehe {}, Biom auf Planhoehe: {}", n.x(), n.z(),
						level.getBiome(new BlockPos(n.x(), 70, n.z())).unwrapKey().map(k -> k.identifier().toString()).orElse("?"),
						planY,
						level.getBiome(new BlockPos(n.x(), planY, n.z())).unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
			}
		}
	}

	/**
	 * Spike 2: Liefert die Welt pro Position das Biom aus dem Plan, und reagieren Vanillas Oberflaechenregeln darauf?
	 * Verglichen wird pro Spalte das Biom der fertigen Welt mit der Plankategorie des zugehoerigen Biom-Viertels.
	 */
	private static void biomeReport(ServerLevel level) {
		Map<SpikeBiomePlan.Category, String> expectedId = new EnumMap<>(SpikeBiomePlan.Category.class);
		expectedId.put(SpikeBiomePlan.Category.OCEAN, "minecraft:ocean");
		expectedId.put(SpikeBiomePlan.Category.RIVER, "minecraft:river");
		expectedId.put(SpikeBiomePlan.Category.SWAMP, "minecraft:swamp");
		expectedId.put(SpikeBiomePlan.Category.DESERT, "minecraft:desert");
		expectedId.put(SpikeBiomePlan.Category.PLAINS, "minecraft:plains");
		Map<SpikeBiomePlan.Category, int[]> counts = new EnumMap<>(SpikeBiomePlan.Category.class);
		Map<SpikeBiomePlan.Category, Map<String, Integer>> topBlocks = new EnumMap<>(SpikeBiomePlan.Category.class);
		for (SpikeBiomePlan.Category c : SpikeBiomePlan.Category.values()) {
			counts.put(c, new int[2]);
			topBlocks.put(c, new TreeMap<>());
		}
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int other = 0;
		int nearBoundary = 0;
		for (int cx = -CHUNK_RADIUS; cx < CHUNK_RADIUS; cx++) {
			for (int cz = -CHUNK_RADIUS; cz < CHUNK_RADIUS; cz++) {
				ChunkAccess chunk = level.getChunk(cx, cz);
				for (int dx = 0; dx < 16; dx += 3) {
					for (int dz = 0; dz < 16; dz += 3) {
						int x = cx * 16 + dx;
						int z = cz * 16 + dz;
						SpikeBiomePlan.Category category = SpikeBiomePlan.categoryForQuart(x >> 2, z >> 2);
						String actual = level.getBiome(pos.set(x, 80, z)).unwrapKey().map(k -> k.identifier().toString()).orElse("?");
						int[] c = counts.get(category);
						c[0]++;
						if (actual.equals(expectedId.get(category))) {
							c[1]++;
						} else {
							// Vanilla glaettet Biom-Abfragen mit einem Zufalls-Offset von etwa einem Viertel (BiomeManager).
							// Eine Abweichung zaehlt nur dann als echt, wenn auch kein Nachbarviertel dieses Biom hat.
							boolean neighbour = false;
							for (int qx = (x >> 2) - 1; qx <= (x >> 2) + 1 && !neighbour; qx++) {
								for (int qz = (z >> 2) - 1; qz <= (z >> 2) + 1 && !neighbour; qz++) {
									neighbour = actual.equals(expectedId.get(SpikeBiomePlan.categoryForQuart(qx, qz)));
								}
							}
							if (neighbour) {
								nearBoundary++;
							} else {
								other++;
							}
						}
						for (int y = maxY; y >= minY; y--) {
							BlockState state = chunk.getBlockState(pos.set(x, y, z));
							if (state.isSolid() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) {
								topBlocks.get(category).merge(state.getBlock().builtInRegistryHolder().key().identifier().getPath(), 1, Integer::sum);
								break;
							}
						}
					}
				}
			}
		}
		for (SpikeBiomePlan.Category category : SpikeBiomePlan.Category.values()) {
			int[] c = counts.get(category);
			PlannedWorldMod.LOGGER.info("[spike] BIOME {}: Spalten {}, Biom wie im Plan {}, oberste Bloecke {}", category, c[0], c[1], topBlocks.get(category));
		}
		PlannedWorldMod.LOGGER.info("[spike] BIOME Abweichung nur durch Glaettung an Viertelgrenzen: {}, echte Abweichungen (auch kein Nachbarviertel passt): {}", nearBoundary, other);
	}

	/**
	 * Spike 7: Zeit pro Chunk. Erst ein Aufwaermlauf (JIT, Caches), dann 16 x 16 frische Chunks, getrennt nach TERRAIN und FULL.
	 * Die Chunks werden nacheinander angefordert, gemessen wird die Wartezeit des Aufrufers.
	 */
	private static void timingReport(ServerLevel level) {
		for (int cx = -48; cx < -40; cx++) {
			for (int cz = -48; cz < -40; cz++) {
				level.getChunk(cx, cz);
			}
		}
		int n = 0;
		long t0 = System.nanoTime();
		for (int cx = 40; cx < 56; cx++) {
			for (int cz = 40; cz < 56; cz++) {
				level.getChunk(cx, cz, ChunkStatus.TERRAIN);
				n++;
			}
		}
		long t1 = System.nanoTime();
		for (int cx = 40; cx < 56; cx++) {
			for (int cz = 40; cz < 56; cz++) {
				level.getChunk(cx, cz);
			}
		}
		long t2 = System.nanoTime();
		PlannedWorldMod.LOGGER.info("[spike] ZEIT Hoehe {} ({}..{}): {} Chunks, bis TERRAIN {} ms ({} ms/Chunk), danach bis FULL weitere {} ms ({} ms/Chunk), gesamt {} ms/Chunk",
				level.getHeight(), level.getMinY(), level.getMaxY(), n,
				(t1 - t0) / 1_000_000, String.format("%.1f", (t1 - t0) / 1e6 / n),
				(t2 - t1) / 1_000_000, String.format("%.1f", (t2 - t1) / 1e6 / n),
				String.format("%.1f", (t2 - t0) / 1e6 / n));
	}

	/** Sucht Blockpositionen, an denen Vanillas Klima ein Biom liefert, in dem ein Dorf entstehen darf. */
	private static List<int[]> findVillageBiomePositions(ServerLevel level, int wanted) {
		BiomeResolver resolver = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
		List<int[]> result = new ArrayList<>();
		for (int z = -1800; z <= 1800 && result.size() < wanted; z += 96) {
			for (int x = -1800; x <= 1800 && result.size() < wanted; x += 96) {
				var biome = resolver.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(70), QuartPos.fromBlock(z));
				boolean villageBiome = biome.is(BiomeTags.HAS_VILLAGE_PLAINS) || biome.is(BiomeTags.HAS_VILLAGE_DESERT)
						|| biome.is(BiomeTags.HAS_VILLAGE_SAVANNA) || biome.is(BiomeTags.HAS_VILLAGE_SNOWY) || biome.is(BiomeTags.HAS_VILLAGE_TAIGA);
				if (!villageBiome) {
					continue;
				}
				boolean farFromOthers = true;
				for (int[] other : result) {
					if (Math.abs(other[0] - x) < 300 && Math.abs(other[1] - z) < 300) {
						farFromOthers = false;
						break;
					}
				}
				if (farFromOthers) {
					result.add(new int[] {x, z});
				}
			}
		}
		return result;
	}

	private static boolean isWater(ServerLevel level, BlockPos pos) {
		return level.getFluidState(pos).is(Fluids.WATER);
	}

	private static Stats measure(ServerLevel level, ChunkStatus status, String label) {
		HeightRaster raster = PlanHolder.raster();
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		int columns = 0;
		int within1 = 0;
		int within2 = 0;
		int worst = 0;
		int outliersLogged = 0;
		long sumAbs = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int cx = -CHUNK_RADIUS; cx < CHUNK_RADIUS; cx++) {
			for (int cz = -CHUNK_RADIUS; cz < CHUNK_RADIUS; cz++) {
				ChunkAccess chunk = level.getChunk(cx, cz, status);
				for (int dx = 0; dx < 16; dx += 3) {
					for (int dz = 0; dz < 16; dz += 3) {
						int x = cx * 16 + dx;
						int z = cz * 16 + dz;
						// Gelaende = oberster feste Block, ohne Laub und Staemme (Features wie Baeume entstehen spaeter).
						// Fluessigkeiten und Pflanzen sind nicht fest und werden uebersprungen.
						int top = minY;
						BlockState topState = null;
						for (int y = maxY; y >= minY; y--) {
							pos.set(x, y, z);
							BlockState state = chunk.getBlockState(pos);
							if (state.isSolid() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) {
								top = y;
								topState = state;
								break;
							}
						}
						// Oberster fester Block y gilt bei Dichte > 0 unterhalb der Planhoehe h: erwartet ceil(h) - 1
						int expected = (int) Math.ceil(raster.sample(x, z)) - 1;
						int diff = Math.abs(top - expected);
						columns++;
						sumAbs += diff;
						worst = Math.max(worst, diff);
						if (diff > 2 && outliersLogged++ < 5) {
							PlannedWorldMod.LOGGER.info("[spike] {} Ausreisser bei ({}, {}): top={} ({}), erwartet={}, Planhoehe={}",
									label, x, z, top, topState, expected, raster.sample(x, z));
						}
						if (diff <= 1) {
							within1++;
						}
						if (diff <= 2) {
							within2++;
						}
					}
				}
			}
		}
		return new Stats(columns, within1, within2, worst, sumAbs / (double) columns);
	}
}
