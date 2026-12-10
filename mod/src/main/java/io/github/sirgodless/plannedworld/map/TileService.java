package io.github.sirgodless.plannedworld.map;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Answers tile requests of the clients: an LRU cache of finished tiles, tiles that are being rendered (shared between
 * players that ask for the same tile) and a limit of tiles in flight per player. The tile itself is rendered on the map
 * thread pool and sent from the server thread. Used by the terrain map and by the layer overlay.
 *
 * @param <K> key of a tile (a record that includes the plan checksum)
 * @param <V> the rendered tile
 */
final class TileService<K, V> {

	private final String label;
	private final int maxPending;
	private final Map<K, V> cache;
	private final Map<K, CompletableFuture<V>> running = new ConcurrentHashMap<>();
	/** Only touched on the server thread. */
	private final Map<UUID, Integer> pending = new HashMap<>();

	/**
	 * @param label      name of the feature in log messages
	 * @param cacheSize  number of finished tiles that are kept
	 * @param maxPending tile requests of one player that may be in flight; more are dropped (the client asks again)
	 */
	TileService(String label, int cacheSize, int maxPending) {
		this.label = label;
		this.maxPending = maxPending;
		this.cache = new LinkedHashMap<>(64, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
				return size() > cacheSize;
			}
		};
	}

	/** Whether a tile of the level overlaps the square world of the given size. */
	static boolean touchesWorld(long worldSize, int level, int tx, int tz) {
		long span = (long) PlanRaster.TILE * PlanRaster.step(level);
		long half = worldSize / 2;
		return (long) tx * span < half && (long) (tx + 1) * span > -half
				&& (long) tz * span < half && (long) (tz + 1) * span > -half;
	}

	/**
	 * Sends the tile to the player: at once if it is cached, otherwise after {@code render} has run on the map pool.
	 * Server thread only.
	 */
	void request(ServerPlayer player, K key, Supplier<V> render, BiConsumer<ServerPlayer, V> send) {
		UUID id = player.getUUID();
		if (pending.getOrDefault(id, 0) >= maxPending) {
			return;
		}
		V ready;
		synchronized (cache) {
			ready = cache.get(key);
		}
		if (ready != null) {
			send.accept(player, ready);
			return;
		}
		pending.merge(id, 1, Integer::sum);
		MinecraftServer server = player.level().getServer();
		CompletableFuture<V> future = running.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(render, MapServer.pool()));
		future.whenComplete((tile, error) -> server.execute(() -> {
			running.remove(key, future);
			pending.computeIfPresent(id, (k, v) -> v <= 1 ? null : v - 1);
			if (error != null) {
				PlannedWorldMod.LOGGER.warn("{}: tile {} failed: {}", label, key, error.toString());
				return;
			}
			synchronized (cache) {
				cache.put(key, tile);
			}
			if (!player.hasDisconnected()) {
				send.accept(player, tile);
			}
		}));
	}

	void forget(UUID player) {
		pending.remove(player);
	}

	void clear() {
		synchronized (cache) {
			cache.clear();
		}
		running.clear();
		pending.clear();
	}
}
