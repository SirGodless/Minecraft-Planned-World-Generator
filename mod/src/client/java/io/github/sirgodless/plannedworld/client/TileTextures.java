package io.github.sirgodless.plannedworld.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Tiles of the map that the server sent, as textures: an LRU cache (the oldest textures are released) and the book of
 * tiles that were asked for but have not arrived yet. Used by the terrain map and by the layer overlay. Only used on the
 * client thread.
 *
 * @param <K> key of a tile
 * @param <V> what is kept per tile (a texture id or a record around it)
 */
final class TileTextures<K, V> {

	/** A requested tile that did not arrive after this long is requested again (nanoseconds). */
	private static final long RETRY_NANOS = 8_000_000_000L;
	private static final int MAX_PENDING = 32;

	private final Map<K, V> tiles;
	private final Map<K, Long> pending = new HashMap<>();
	private final Consumer<V> release;

	/**
	 * @param maxTiles number of textures that are kept
	 * @param release  called when a texture leaves the cache
	 */
	TileTextures(int maxTiles, Consumer<V> release) {
		this.release = release;
		this.tiles = new LinkedHashMap<>(64, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
				if (size() > maxTiles) {
					release.accept(eldest.getValue());
					return true;
				}
				return false;
			}
		};
	}

	/** The texture of the tile or {@code null}; marks the tile as used. */
	V get(K key) {
		return tiles.get(key);
	}

	boolean contains(K key) {
		return tiles.containsKey(key);
	}

	/** Whether the tile should be asked for now: it is neither there nor on its way, and not too many are in flight. */
	boolean shouldRequest(K key) {
		if (tiles.containsKey(key) || pending.size() >= MAX_PENDING) {
			return false;
		}
		long now = System.nanoTime();
		Long since = pending.get(key);
		if (since != null && now - since < RETRY_NANOS) {
			return false;
		}
		pending.put(key, now);
		return true;
	}

	/** The server answered for this tile. */
	void arrived(K key) {
		pending.remove(key);
	}

	void put(K key, V value) {
		tiles.put(key, value);
	}

	int pending() {
		return pending.size();
	}

	/** Releases all textures and forgets what was asked for. */
	void clear() {
		for (V v : tiles.values()) {
			release.accept(v);
		}
		tiles.clear();
		pending.clear();
	}

	/** Uploads the image as texture {@code id}; {@code fill} writes the pixels. */
	static void upload(Identifier id, String name, int size, Consumer<NativeImage> fill) {
		DynamicTexture tex = new DynamicTexture(() -> name, size, size, false);
		fill.accept(tex.getPixels());
		tex.upload();
		Minecraft.getInstance().getTextureManager().register(id, tex);
	}

	static void release(Identifier id) {
		Minecraft.getInstance().getTextureManager().release(id);
	}
}
