package io.github.sirgodless.plannedworld.client;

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
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Client side state of the debug views of the plan: which layer is selected, the side panel with the values around the
 * player, the overlay on the map, and the tile textures of the layer. Only used on the client thread.
 */
public final class LayerClient {

	public record LayerTileKey(String layer, Mode mode, int level, int tx, int tz) {
	}

	private static final int MAX_TILES = 160;
	private static final long RETRY_NANOS = 8_000_000_000L;
	private static final int MAX_PENDING = 32;
	/** Opacity of the overlay on the map. */
	private static final int OVERLAY_ALPHA = 0xB4;
	/** The values around the player are asked for again after this long, or after the player moved this far (blocks). */
	private static final long AROUND_NANOS = 1_500_000_000L;
	private static final int AROUND_MOVE = 6;
	/** Radius in blocks of the area the side panel looks at. */
	public static final int AROUND_RADIUS = 128;

	private static int selected = Layers.indexOf("temperature");
	private static boolean panel;
	private static boolean overlay;
	private static Mode overlayMode = Mode.ACTUAL;

	private static final Map<LayerTileKey, Identifier> TILES = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<LayerTileKey, Identifier> eldest) {
			if (size() > MAX_TILES) {
				release(eldest.getValue());
				return true;
			}
			return false;
		}
	};
	private static final Map<LayerTileKey, Long> PENDING = new HashMap<>();

	private static AroundData around;
	private static long aroundAsked;
	private static int askedX;
	private static int askedZ;
	private static String askedLayer = "";

	private LayerClient() {
	}

	// --- selection ---

	public static Layer layer() {
		return Layers.ALL.get(selected);
	}

	public static int selectedIndex() {
		return selected;
	}

	public static void select(int index) {
		int n = Layers.ALL.size();
		selected = ((index % n) + n) % n;
		// The old panel values belong to another layer
		around = null;
		aroundAsked = 0;
	}

	public static void step(int delta) {
		select(selected + delta);
	}

	public static boolean panelVisible() {
		return panel;
	}

	public static void togglePanel() {
		panel = !panel;
		aroundAsked = 0;
	}

	public static boolean overlayOn() {
		return overlay;
	}

	public static void setOverlay(boolean on) {
		overlay = on;
	}

	public static Mode overlayMode() {
		return overlayMode;
	}

	public static void setOverlayMode(Mode m) {
		overlayMode = m;
	}

	// --- values around the player ---

	/** The latest answer for the selected layer, or {@code null}. */
	public static AroundData around() {
		return around != null && around.layer().equals(layer().id()) ? around : null;
	}

	/** Called every client tick: asks the server for the values around the player while the panel is shown. */
	static void tick(Minecraft mc) {
		if (!panel || mc.player == null || !MapClient.serverHasMod() || MapClient.state() != MapClient.State.READY) {
			return;
		}
		int x = (int) Math.floor(mc.player.getX());
		int z = (int) Math.floor(mc.player.getZ());
		long now = System.nanoTime();
		boolean moved = Math.abs(x - askedX) >= AROUND_MOVE || Math.abs(z - askedZ) >= AROUND_MOVE;
		boolean otherLayer = !askedLayer.equals(layer().id());
		if (otherLayer || moved || now - aroundAsked > AROUND_NANOS) {
			aroundAsked = now;
			askedX = x;
			askedZ = z;
			askedLayer = layer().id();
			ClientPlayNetworking.send(new AroundRequest(layer().id(), x, z, AROUND_RADIUS));
		}
	}

	static void onAround(AroundData data) {
		around = data;
	}

	// --- tiles for the map overlay ---

	public static Identifier tile(LayerTileKey key) {
		return TILES.get(key);
	}

	public static void requestTile(LayerTileKey key) {
		if (TILES.containsKey(key) || PENDING.size() >= MAX_PENDING) {
			return;
		}
		long now = System.nanoTime();
		Long since = PENDING.get(key);
		if (since != null && now - since < RETRY_NANOS) {
			return;
		}
		PENDING.put(key, now);
		ClientPlayNetworking.send(new LayerTileRequest(key.layer(), key.mode().ordinal(), key.level(), key.tx(), key.tz()));
	}

	static void onTile(LayerTileData t) {
		Layer layer = Layers.byId(t.layer());
		if (layer == null || t.mode() < 0 || t.mode() >= Mode.values().length) {
			return;
		}
		LayerTileKey key = new LayerTileKey(t.layer(), Mode.values()[t.mode()], t.level(), t.tx(), t.tz());
		PENDING.remove(key);
		int n = PlanRaster.TILE * PlanRaster.TILE;
		if (t.values().length != n * 2 || TILES.containsKey(key)) {
			return;
		}
		int sea = MapClient.seaLevel();
		DynamicTexture tex = new DynamicTexture(() -> "plannedworld layer tile", PlanRaster.TILE, PlanRaster.TILE, false);
		NativeImage img = tex.getPixels();
		ByteBuffer b = ByteBuffer.wrap(t.values());
		for (int p = 0; p < n; p++) {
			int q = b.getShort() & 0xFFFF;
			int argb = 0;
			if (q != LayerRaster.NONE) {
				int rgb = layer.categorical() ? layer.rgb(q, sea) : layer.rgbOfFraction(q / 65534.0);
				argb = (OVERLAY_ALPHA << 24) | (rgb & 0xFFFFFF);
			}
			img.setPixel(p % PlanRaster.TILE, p / PlanRaster.TILE, argb);
		}
		tex.upload();
		Identifier id = Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID,
				"layer/" + key.layer() + "_" + key.mode().ordinal() + "_" + key.level() + "_" + key.tx() + "_" + key.tz());
		Minecraft.getInstance().getTextureManager().register(id, tex);
		TILES.put(key, id);
	}

	private static void release(Identifier id) {
		Minecraft.getInstance().getTextureManager().release(id);
	}

	/** Forgets everything (disconnect). */
	static void reset() {
		for (Identifier id : TILES.values()) {
			release(id);
		}
		TILES.clear();
		PENDING.clear();
		around = null;
		aroundAsked = 0;
		askedLayer = "";
		overlay = false;
		panel = false;
	}
}
