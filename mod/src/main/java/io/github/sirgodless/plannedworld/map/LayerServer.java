package io.github.sirgodless.plannedworld.map;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.core.layers.Layer;
import io.github.sirgodless.plannedworld.core.layers.LayerRaster;
import io.github.sirgodless.plannedworld.core.layers.Layers;
import io.github.sirgodless.plannedworld.core.layers.Mode;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.map.MapPayloads.AroundData;
import io.github.sirgodless.plannedworld.map.MapPayloads.AroundRequest;
import io.github.sirgodless.plannedworld.map.MapPayloads.LayerTileData;
import io.github.sirgodless.plannedworld.map.MapPayloads.LayerTileRequest;
import io.github.sirgodless.plannedworld.worldgen.PlanProvider;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server side of the debug views of the plan: tiles of a layer for the map overlay and the values around a player for the
 * side panel. Same rules as the map: only for clients that have the mod, only with the permission level of a gamemaster,
 * and everything is computed from the plan alone.
 */
public final class LayerServer {

	/** A layer tile is 32 KB, so this is about 16 MB. */
	private static final int TILE_CACHE = 512;
	private static final int MAX_PENDING = 48;
	/** Grid of the values around the player: 33 x 33 points. */
	static final int AROUND_N = 33;
	static final int MIN_RADIUS = 16;
	static final int MAX_RADIUS = 512;

	private record TileKey(String checksum, String layer, int mode, int level, int tx, int tz) {
	}

	private static final Map<TileKey, byte[]> TILES = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<TileKey, byte[]> eldest) {
			return size() > TILE_CACHE;
		}
	};
	private static final Map<TileKey, CompletableFuture<byte[]>> RUNNING = new ConcurrentHashMap<>();
	/** Only touched on the server thread. */
	private static final Map<UUID, Integer> PENDING = new HashMap<>();
	private static final Set<UUID> AROUND_RUNNING = new HashSet<>();

	private LayerServer() {
	}

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(LayerTileRequest.TYPE, (p, ctx) -> onTile(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(AroundRequest.TYPE, (p, ctx) -> onAround(ctx.player(), p));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			PENDING.remove(handler.getPlayer().getUUID());
			AROUND_RUNNING.remove(handler.getPlayer().getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			synchronized (TILES) {
				TILES.clear();
			}
			RUNNING.clear();
			PENDING.clear();
			AROUND_RUNNING.clear();
		});
	}

	/** The bytes of a tile of quantized values, two bytes per pixel, big endian. */
	static byte[] bytes(short[] values) {
		ByteBuffer b = ByteBuffer.allocate(values.length * 2);
		for (short v : values) {
			b.putShort(v);
		}
		return b.array();
	}

	private static void onTile(ServerPlayer player, LayerTileRequest req) {
		if (!MapServer.allowed(player)) {
			return;
		}
		PlanProvider.Entry entry = MapServer.entryOf(player);
		Layer layer = Layers.byId(req.layer());
		if (entry == null || layer == null || req.mode() < 0 || req.mode() >= Mode.values().length
				|| req.level() < 0 || req.level() > PlanRaster.MAX_LEVEL) {
			return;
		}
		long worldSize = entry.plan().document().worldSize();
		long span = (long) PlanRaster.TILE * PlanRaster.step(req.level());
		long half = worldSize / 2;
		if ((long) req.tx() * span >= half || (long) (req.tx() + 1) * span <= -half
				|| (long) req.tz() * span >= half || (long) (req.tz() + 1) * span <= -half) {
			return;
		}
		UUID id = player.getUUID();
		if (PENDING.getOrDefault(id, 0) >= MAX_PENDING) {
			return;
		}
		Mode mode = Mode.values()[req.mode()];
		TileKey key = new TileKey(entry.plan().documentChecksum(), layer.id(), req.mode(), req.level(), req.tx(), req.tz());
		byte[] ready;
		synchronized (TILES) {
			ready = TILES.get(key);
		}
		if (ready != null) {
			send(player, key, ready);
			return;
		}
		PENDING.merge(id, 1, Integer::sum);
		MinecraftServer server = player.level().getServer();
		CompletableFuture<byte[]> future = RUNNING.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(
				() -> bytes(LayerRaster.render(entry.sampler(), worldSize, layer, mode, key.level(), key.tx(), key.tz())), MapServer.pool()));
		future.whenComplete((data, error) -> server.execute(() -> {
			RUNNING.remove(key, future);
			PENDING.computeIfPresent(id, (k, v) -> v <= 1 ? null : v - 1);
			if (error != null) {
				PlannedWorldMod.LOGGER.warn("Layer view: tile {} failed: {}", key, error.toString());
				return;
			}
			synchronized (TILES) {
				TILES.put(key, data);
			}
			if (!player.hasDisconnected()) {
				send(player, key, data);
			}
		}));
	}

	private static void send(ServerPlayer player, TileKey key, byte[] data) {
		ServerPlayNetworking.send(player, new LayerTileData(key.layer(), key.mode(), key.level(), key.tx(), key.tz(), data));
	}

	private static void onAround(ServerPlayer player, AroundRequest req) {
		if (!MapServer.allowed(player)) {
			return;
		}
		PlanProvider.Entry entry = MapServer.entryOf(player);
		Layer layer = Layers.byId(req.layer());
		UUID id = player.getUUID();
		if (entry == null || layer == null || !AROUND_RUNNING.add(id)) {
			return;
		}
		int radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, req.radius()));
		double spacing = radius / (double) (AROUND_N / 2);
		long worldSize = entry.plan().document().worldSize();
		MinecraftServer server = player.level().getServer();
		CompletableFuture.supplyAsync(() -> LayerRaster.around(entry.sampler(), worldSize, layer, req.x(), req.z(), AROUND_N, spacing), MapServer.pool())
				.whenComplete((a, error) -> server.execute(() -> {
					AROUND_RUNNING.remove(id);
					if (error != null) {
						PlannedWorldMod.LOGGER.warn("Layer view: values around a position failed: {}", error.toString());
						return;
					}
					if (!player.hasDisconnected()) {
						ServerPlayNetworking.send(player, answer(layer, req, a));
					}
				}));
	}

	static AroundData answer(Layer layer, AroundRequest req, LayerRaster.Around a) {
		int count = Layers.ALL.size();
		String[] ids = new String[count];
		float[] cp = new float[count];
		float[] ca = new float[count];
		for (int i = 0; i < count; i++) {
			ids[i] = Layers.ALL.get(i).id();
			cp[i] = (float) a.centerPlan()[i];
			ca[i] = (float) a.centerActual()[i];
		}
		return new AroundData(layer.id(), req.x(), req.z(), a.n(), (float) a.spacing(), a.plan(), a.actual(), ids, cp, ca);
	}
}
