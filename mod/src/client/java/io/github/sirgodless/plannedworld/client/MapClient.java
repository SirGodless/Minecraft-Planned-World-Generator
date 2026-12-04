package io.github.sirgodless.plannedworld.client;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.core.raster.MapFeature;
import io.github.sirgodless.plannedworld.core.raster.MapFeatures;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.map.MapPayloads.FeatureBlock;
import io.github.sirgodless.plannedworld.map.MapPayloads.MapInfo;
import io.github.sirgodless.plannedworld.map.MapPayloads.MapRequest;
import io.github.sirgodless.plannedworld.map.MapPayloads.TileData;
import io.github.sirgodless.plannedworld.map.MapPayloads.TileRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Client side state of the plan map: what the server said about the plan, the features, and the terrain tiles as
 * textures. Only used on the client thread (the network handlers run there).
 */
public final class MapClient {

	public enum State { IDLE, LOADING, READY, DENIED, NO_PLAN, NO_RESOLUTION }

	public record TileKey(int level, int tx, int tz) {
	}

	/** Tile as texture; {@code id} is registered at the texture manager. */
	public record TileTexture(Identifier id) {
	}

	private static final int MAX_TILES = 320;
	/** A requested tile that did not arrive after this long is requested again (nanoseconds). */
	private static final long RETRY_NANOS = 8_000_000_000L;
	private static final int MAX_PENDING = 32;

	private static State state = State.IDLE;
	private static long worldSize;
	private static int seaLevel;
	/** Checksum of the plan whose features are complete; sent with the next request. */
	private static String checksum = "";
	private static String incomingChecksum = "";
	private static int expectedBlocks;
	private static final List<byte[]> INCOMING = new ArrayList<>();
	private static List<MapFeature> features = List.of();
	private static final Map<TileKey, Long> PENDING = new HashMap<>();
	private static final Map<TileKey, TileTexture> TILES = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<TileKey, TileTexture> eldest) {
			if (size() > MAX_TILES) {
				release(eldest.getValue());
				return true;
			}
			return false;
		}
	};

	private MapClient() {
	}

	public static State state() {
		return state;
	}

	public static long worldSize() {
		return worldSize;
	}

	public static int seaLevel() {
		return seaLevel;
	}

	public static List<MapFeature> features() {
		return features;
	}

	public static int loadedBlocks() {
		return INCOMING.size();
	}

	public static int expectedBlocks() {
		return expectedBlocks;
	}

	public static int pendingTiles() {
		return PENDING.size();
	}

	/** Whether the server announced the channel, i.e. the mod is installed there. */
	public static boolean serverHasMod() {
		return ClientPlayNetworking.canSend(MapRequest.TYPE);
	}

	/** Asks the server for the plan (features only if the checksum differs). */
	public static void requestPlan() {
		state = state == State.READY ? State.READY : State.LOADING;
		ClientPlayNetworking.send(new MapRequest(checksum));
	}

	static void onInfo(MapInfo info) {
		switch (info.status()) {
			case DENIED -> state = State.DENIED;
			case NO_PLAN -> state = State.NO_PLAN;
			case NO_RESOLUTION -> state = State.NO_RESOLUTION;
			case UNCHANGED -> {
				worldSize = info.worldSize();
				seaLevel = info.seaLevel();
				state = State.READY;
			}
			case OK -> {
				worldSize = info.worldSize();
				seaLevel = info.seaLevel();
				incomingChecksum = info.checksum();
				expectedBlocks = info.blocks();
				INCOMING.clear();
				state = State.LOADING;
				if (expectedBlocks == 0) {
					finishFeatures();
				}
			}
		}
	}

	static void onBlock(FeatureBlock block) {
		if (state != State.LOADING || !block.checksum().equals(incomingChecksum)) {
			return;
		}
		INCOMING.add(block.data());
		if (INCOMING.size() >= expectedBlocks) {
			finishFeatures();
		}
	}

	private static void finishFeatures() {
		List<MapFeature> all = new ArrayList<>();
		try {
			for (byte[] b : INCOMING) {
				all.addAll(MapFeatures.decode(b));
			}
		} catch (IllegalArgumentException e) {
			PlannedWorldMod.LOGGER.warn("Plan map: damaged feature data from the server: {}", e.getMessage());
			INCOMING.clear();
			state = State.NO_RESOLUTION;
			return;
		}
		// Not generated at the bottom, active on top; the order inside a group stays
		all.sort(Comparator.comparingInt(f -> -f.status().ordinal()));
		if (!incomingChecksum.equals(checksum)) {
			clearTiles();
		}
		features = List.copyOf(all);
		checksum = incomingChecksum;
		INCOMING.clear();
		state = State.READY;
	}

	/** Texture of the tile or {@code null}; marks the tile as used. */
	public static TileTexture tile(TileKey key) {
		return TILES.get(key);
	}

	/** Asks for the tile if it is neither there nor on its way. */
	public static void requestTile(TileKey key) {
		if (TILES.containsKey(key) || PENDING.size() >= MAX_PENDING) {
			return;
		}
		long now = System.nanoTime();
		Long since = PENDING.get(key);
		if (since != null && now - since < RETRY_NANOS) {
			return;
		}
		PENDING.put(key, now);
		ClientPlayNetworking.send(new TileRequest(key.level(), key.tx(), key.tz()));
	}

	static void onTile(TileData t) {
		TileKey key = new TileKey(t.level(), t.tx(), t.tz());
		PENDING.remove(key);
		int n = PlanRaster.TILE * PlanRaster.TILE;
		if (t.surface().length != n || t.shade().length != n || TILES.containsKey(key)) {
			return;
		}
		DynamicTexture tex = new DynamicTexture(() -> "plannedworld map tile", PlanRaster.TILE, PlanRaster.TILE, false);
		NativeImage img = tex.getPixels();
		for (int z = 0; z < PlanRaster.TILE; z++) {
			for (int x = 0; x < PlanRaster.TILE; x++) {
				int p = z * PlanRaster.TILE + x;
				img.setPixel(x, z, 0xFF000000 | PlanRaster.rgb(t.surface()[p] & 0xFF, t.shade()[p]));
			}
		}
		tex.upload();
		Identifier id = Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "map/tile_" + key.level() + "_" + key.tx() + "_" + key.tz());
		Minecraft.getInstance().getTextureManager().register(id, tex);
		TILES.put(key, new TileTexture(id));
	}

	private static void release(TileTexture t) {
		Minecraft.getInstance().getTextureManager().release(t.id());
	}

	private static void clearTiles() {
		for (TileTexture t : TILES.values()) {
			release(t);
		}
		TILES.clear();
		PENDING.clear();
	}

	/** Forgets everything (disconnect). */
	static void reset() {
		clearTiles();
		features = List.of();
		INCOMING.clear();
		checksum = "";
		incomingChecksum = "";
		expectedBlocks = 0;
		state = State.IDLE;
	}
}
