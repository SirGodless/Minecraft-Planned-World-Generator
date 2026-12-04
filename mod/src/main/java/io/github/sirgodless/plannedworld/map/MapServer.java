package io.github.sirgodless.plannedworld.map;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.core.BakedPlan;
import io.github.sirgodless.plannedworld.core.raster.MapFeature;
import io.github.sirgodless.plannedworld.core.raster.MapFeatures;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import io.github.sirgodless.plannedworld.debug.HoloCommand;
import io.github.sirgodless.plannedworld.map.MapPayloads.FeatureBlock;
import io.github.sirgodless.plannedworld.map.MapPayloads.MapInfo;
import io.github.sirgodless.plannedworld.map.MapPayloads.MapRequest;
import io.github.sirgodless.plannedworld.map.MapPayloads.Status;
import io.github.sirgodless.plannedworld.map.MapPayloads.TeleportRequest;
import io.github.sirgodless.plannedworld.map.MapPayloads.TileData;
import io.github.sirgodless.plannedworld.map.MapPayloads.TileRequest;
import io.github.sirgodless.plannedworld.worldgen.PlanProvider;
import io.github.sirgodless.plannedworld.worldgen.PlannedChunkGenerator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server side of the plan map: answers requests of clients that have the mod. Features and terrain come from the plan
 * (resolution and terrain sampler), no chunk has to exist. Everything needs the permission level of a gamemaster:
 * the map shows the whole plan, which is a creator tool and would give away the world in a survival game.
 */
public final class MapServer {

	private static final int TILE_CACHE = 768;
	/** Tile requests of one player that may be in flight at the same time; more are dropped (the client asks again). */
	private static final int MAX_PENDING = 48;

	private record TileKey(String checksum, int level, int tx, int tz) {
	}

	private static final Map<TileKey, PlanRaster.Tile> TILES = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<TileKey, PlanRaster.Tile> eldest) {
			return size() > TILE_CACHE;
		}
	};
	private static final Map<TileKey, CompletableFuture<PlanRaster.Tile>> RUNNING = new ConcurrentHashMap<>();
	/** Encoded feature blocks per plan checksum (one plan per world). */
	private static final Map<String, List<byte[]>> BLOCKS = new HashMap<>();
	/** Pending tile requests per player; only touched on the server thread. */
	private static final Map<UUID, Integer> PENDING = new HashMap<>();
	private static ExecutorService pool;

	private MapServer() {
	}

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(MapRequest.TYPE, (p, ctx) -> onMapRequest(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(TileRequest.TYPE, (p, ctx) -> onTileRequest(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(TeleportRequest.TYPE, (p, ctx) -> onTeleport(ctx.player(), p));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PENDING.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(MapServer::stop);
	}

	private static synchronized ExecutorService pool() {
		if (pool == null) {
			pool = Executors.newFixedThreadPool(2, r -> {
				Thread t = new Thread(r, "plannedworld-map");
				t.setDaemon(true);
				return t;
			});
		}
		return pool;
	}

	private static void stop(MinecraftServer server) {
		synchronized (MapServer.class) {
			if (pool != null) {
				pool.shutdownNow();
				pool = null;
			}
		}
		synchronized (TILES) {
			TILES.clear();
		}
		RUNNING.clear();
		BLOCKS.clear();
		PENDING.clear();
	}

	static boolean allowed(ServerPlayer player) {
		return Commands.LEVEL_GAMEMASTERS.check(player.permissions());
	}

	private static PlanProvider.Entry entryOf(ServerPlayer player) {
		if (player.level().getChunkSource().getGenerator() instanceof PlannedChunkGenerator g) {
			return g.plan();
		}
		return null;
	}

	private static void onMapRequest(ServerPlayer player, MapRequest req) {
		if (!allowed(player)) {
			ServerPlayNetworking.send(player, MapInfo.of(Status.DENIED));
			return;
		}
		PlanProvider.Entry entry = entryOf(player);
		if (entry == null) {
			ServerPlayNetworking.send(player, MapInfo.of(Status.NO_PLAN));
			return;
		}
		String checksum = entry.plan().documentChecksum();
		long worldSize = entry.plan().document().worldSize();
		int sea = entry.sampler().seaLevel();
		if (checksum.equals(req.knownChecksum())) {
			ServerPlayNetworking.send(player, new MapInfo(Status.UNCHANGED, worldSize, sea, checksum, 0));
			return;
		}
		List<byte[]> blocks = featureBlocks(entry, checksum);
		if (blocks == null) {
			ServerPlayNetworking.send(player, MapInfo.of(Status.NO_RESOLUTION));
			return;
		}
		ServerPlayNetworking.send(player, new MapInfo(Status.OK, worldSize, sea, checksum, blocks.size()));
		for (int i = 0; i < blocks.size(); i++) {
			ServerPlayNetworking.send(player, new FeatureBlock(checksum, i, blocks.get(i)));
		}
	}

	/** The encoded features of the plan, or {@code null} if the stored resolution is missing or unreadable. */
	private static List<byte[]> featureBlocks(PlanProvider.Entry entry, String checksum) {
		List<byte[]> cached = BLOCKS.get(checksum);
		if (cached != null) {
			return cached;
		}
		BakedPlan.Resolution res;
		try {
			res = HoloCommand.resolution(entry);
		} catch (RuntimeException e) {
			PlannedWorldMod.LOGGER.warn("Map: the stored resolution is not readable: {}", e.getMessage());
			return null;
		}
		if (res == null) {
			return null;
		}
		List<MapFeature> features = MapFeatures.of(res.plan(), res.messages());
		List<byte[]> blocks = MapFeatures.encode(features, MapPayloads.MAX_BLOCK_BYTES);
		BLOCKS.put(checksum, blocks);
		return blocks;
	}

	private static void onTileRequest(ServerPlayer player, TileRequest req) {
		if (!allowed(player)) {
			return;
		}
		PlanProvider.Entry entry = entryOf(player);
		if (entry == null || req.level() < 0 || req.level() > PlanRaster.MAX_LEVEL) {
			return;
		}
		long worldSize = entry.plan().document().worldSize();
		long span = (long) PlanRaster.TILE * PlanRaster.step(req.level());
		long half = worldSize / 2;
		// Only tiles that touch the world
		if ((long) req.tx() * span >= half || (long) (req.tx() + 1) * span <= -half
				|| (long) req.tz() * span >= half || (long) (req.tz() + 1) * span <= -half) {
			return;
		}
		UUID id = player.getUUID();
		if (PENDING.getOrDefault(id, 0) >= MAX_PENDING) {
			return;
		}
		TileKey key = new TileKey(entry.plan().documentChecksum(), req.level(), req.tx(), req.tz());
		PlanRaster.Tile ready;
		synchronized (TILES) {
			ready = TILES.get(key);
		}
		if (ready != null) {
			send(player, key, ready);
			return;
		}
		PENDING.merge(id, 1, Integer::sum);
		MinecraftServer server = player.level().getServer();
		CompletableFuture<PlanRaster.Tile> future = RUNNING.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(
				() -> PlanRaster.render(entry.sampler(), worldSize, key.level(), key.tx(), key.tz()), pool()));
		future.whenComplete((tile, error) -> server.execute(() -> {
			RUNNING.remove(key, future);
			PENDING.computeIfPresent(id, (k, v) -> v <= 1 ? null : v - 1);
			if (error != null) {
				PlannedWorldMod.LOGGER.warn("Map: tile {} failed: {}", key, error.toString());
				return;
			}
			synchronized (TILES) {
				TILES.put(key, tile);
			}
			if (!player.hasDisconnected()) {
				send(player, key, tile);
			}
		}));
	}

	private static void send(ServerPlayer player, TileKey key, PlanRaster.Tile tile) {
		ServerPlayNetworking.send(player, new TileData(key.level(), key.tx(), key.tz(), tile.surface(), tile.shade()));
	}

	private static void onTeleport(ServerPlayer player, TeleportRequest req) {
		if (!allowed(player)) {
			return;
		}
		PlanProvider.Entry entry = entryOf(player);
		if (entry == null) {
			return;
		}
		long half = entry.plan().document().worldSize() / 2;
		if (req.x() < -half || req.x() >= half || req.z() < -half || req.z() >= half) {
			return;
		}
		// Surface height from the plan, so the player lands on the ground (or on the water) even if the chunk does not exist yet
		Column c = entry.sampler().column(req.x(), req.z());
		int y = Math.max(c.top() + 1, c.water());
		MinecraftServer server = player.level().getServer();
		// The vanilla command checks the rights of the player itself and answers in the usual way
		server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "tp @s " + req.x() + ".5 " + y + " " + req.z() + ".5");
	}
}
