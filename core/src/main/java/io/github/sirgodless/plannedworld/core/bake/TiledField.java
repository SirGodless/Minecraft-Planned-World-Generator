package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.CellFunction;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Field in tiles of 256 x 256 cells that only come into existence on demand. No array grows larger than one
 * tile, so the world size is not limited by Java's array limit (design doc, section 12).
 * Values are {@code float}.
 */
public final class TiledField implements FieldGrid {

	/** Tile edge of dense fields in cells (see {@link FieldDef#tileCells()}). */
	public static final int TILE = FieldDef.DENSE_TILE;

	private final FieldDef def;
	private final long worldSize;
	private final int cellsPerSide;
	private final int tile;
	private final int tilesPerSide;
	private final int threads;
	/**
	 * Key of a tile in the map. The plain {@code Long} hash is {@code tx ^ tz}, so a field with many tiles puts them into very
	 * few buckets and every lookup walks a tree. The key value itself (stored in files and sorted for checksums) stays the
	 * same; only the hash of the map key is mixed.
	 */
	private record TileKey(long key) {
		@Override
		public int hashCode() {
			long h = key * 0x9E3779B97F4A7C15L;
			return (int) (h ^ (h >>> 32));
		}
	}

	private final ConcurrentHashMap<TileKey, float[]> tiles = new ConcurrentHashMap<>();

	public TiledField(FieldDef def, long worldSize, int threads) {
		this.def = def;
		this.worldSize = worldSize;
		long cells = (worldSize + def.cellBlocks() - 1) / def.cellBlocks();
		if (cells > Integer.MAX_VALUE) {
			throw new IllegalArgumentException("Too many cells per side: " + cells);
		}
		this.cellsPerSide = (int) cells;
		this.tile = def.tileCells();
		this.tilesPerSide = (cellsPerSide + tile - 1) / tile;
		this.threads = Math.max(1, threads);
	}

	@Override
	public Id id() {
		return def.id();
	}

	@Override
	public int cellBlocks() {
		return def.cellBlocks();
	}

	@Override
	public int cellsPerSide() {
		return cellsPerSide;
	}

	public int tileCells() {
		return tile;
	}

	public FieldDef def() {
		return def;
	}

	public int tileCount() {
		return tiles.size();
	}

	private static long key(int tx, int tz) {
		return ((long) tx << 32) | (tz & 0xFFFFFFFFL);
	}

	private boolean inside(int cx, int cz) {
		return cx >= 0 && cz >= 0 && cx < cellsPerSide && cz < cellsPerSide;
	}

	@Override
	public double get(int cx, int cz) {
		if (!inside(cx, cz)) {
			return def.defaultValue();
		}
		float[] t = tiles.get(new TileKey(key(cx / tile, cz / tile)));
		return t == null ? def.defaultValue() : t[(cz % tile) * tile + (cx % tile)];
	}

	@Override
	public void set(int cx, int cz, double value) {
		if (!inside(cx, cz)) {
			throw new IndexOutOfBoundsException("Cell outside the world: " + cx + ", " + cz);
		}
		tile(cx / tile, cz / tile)[(cz % tile) * tile + (cx % tile)] = (float) value;
	}

	private float[] tile(int tx, int tz) {
		return tiles.computeIfAbsent(new TileKey(key(tx, tz)), k -> {
			float[] t = new float[tile * tile];
			java.util.Arrays.fill(t, (float) def.defaultValue());
			return t;
		});
	}

	@Override
	public double sample(double x, double z) {
		// sample points are the cell centers
		double fx = (x + worldSize / 2.0) / def.cellBlocks() - 0.5;
		double fz = (z + worldSize / 2.0) / def.cellBlocks() - 0.5;
		int x0 = (int) Math.floor(fx);
		int z0 = (int) Math.floor(fz);
		double tx = fx - x0;
		double tz = fz - z0;
		double a = get(x0, z0);
		double b = get(x0 + 1, z0);
		double c = get(x0, z0 + 1);
		double d = get(x0 + 1, z0 + 1);
		return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
	}

	@Override
	public double nearest(double x, double z) {
		return get((int) Math.floor((x + worldSize / 2.0) / def.cellBlocks()), (int) Math.floor((z + worldSize / 2.0) / def.cellBlocks()));
	}

	/** Center of the cell in world coordinates. */
	public double centerX(int cx) {
		return -worldSize / 2.0 + (cx + 0.5) * def.cellBlocks();
	}

	@Override
	public void fill(CellFunction f) {
		int total = tilesPerSide * tilesPerSide;
		if (threads == 1 || total == 1) {
			for (int i = 0; i < total; i++) {
				fillTile(i, f);
			}
			return;
		}
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		try {
			List<Future<?>> futures = new ArrayList<>();
			int per = (total + threads - 1) / threads;
			for (int start = 0; start < total; start += per) {
				int from = start;
				int to = Math.min(total, start + per);
				futures.add(pool.submit(() -> {
					for (int i = from; i < to; i++) {
						fillTile(i, f);
					}
				}));
			}
			for (Future<?> fu : futures) {
				fu.get();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		} catch (ExecutionException e) {
			throw new IllegalStateException(e.getCause());
		} finally {
			pool.shutdownNow();
		}
	}

	private void fillTile(int index, CellFunction f) {
		int tx = index % tilesPerSide;
		int tz = index / tilesPerSide;
		float[] t = tile(tx, tz);
		for (int lz = 0; lz < tile; lz++) {
			int cz = tz * tile + lz;
			if (cz >= cellsPerSide) {
				break;
			}
			for (int lx = 0; lx < tile; lx++) {
				int cx = tx * tile + lx;
				if (cx >= cellsPerSide) {
					break;
				}
				t[lz * tile + lx] = (float) f.apply(centerX(cx), centerX(cz));
			}
		}
	}

	/** Tile keys ascending. */
	long[] sortedTileKeys() {
		return tiles.keySet().stream().mapToLong(TileKey::key).sorted().toArray();
	}

	float[] tileData(long key) {
		return tiles.get(new TileKey(key));
	}

	/** Sets a whole tile (when loading). */
	void putTile(long key, float[] data) {
		tiles.put(new TileKey(key), data);
	}

	static long tileKey(int tx, int tz) {
		return key(tx, tz);
	}

	/** SHA-256 over tile keys (ascending) and values. Tiles that do not exist do not count. */
	public String checksum() {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			md.update(def.id().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
			long[] keys = sortedTileKeys();
			java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(8 + tile * tile * 4);
			for (long k : keys) {
				buf.clear();
				buf.putLong(k);
				for (float v : tiles.get(new TileKey(k))) {
					buf.putInt(Float.floatToRawIntBits(v));
				}
				md.update(buf.array(), 0, buf.position());
			}
			return HexFormat.of().formatHex(md.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
