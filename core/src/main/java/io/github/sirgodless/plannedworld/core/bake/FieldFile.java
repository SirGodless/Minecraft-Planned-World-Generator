package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.core.util.Bin;
import io.github.sirgodless.plannedworld.core.util.Crc;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * File with all levels and tiles of a field. Layout: header (magic, version, field metadata), the
 * packed tiles one after another, an index (level, tile key, position, length) and at the end
 * {@code indexOffset, indexLength, CRC of the index, magic}. Tiles are sorted by (level, key).
 */
final class FieldFile {

	private static final byte[] HEAD = {'P', 'W', 'F', 'D'};
	private static final byte[] TAIL = {'P', 'W', 'F', 'E'};
	private static final int VERSION = 2;
	private static final int FOOTER = 8 + 4 + 4 + 4;

	private FieldFile() {
	}

	/** Describes where a tile is located. */
	record Entry(long offset, int length) {
	}

	record Meta(Id id, int cellBlocks, long worldSize, double defaultValue, int levels, boolean sparse) {

		int tileCells() {
			return sparse ? FieldDef.SPARSE_TILE : FieldDef.DENSE_TILE;
		}
	}

	/** Key made of level and tile key. */
	record Key(int level, long tile) {
	}

	static void write(Path file, FieldDef def, long worldSize, List<TiledField> levels) throws IOException {
		Bin.Writer head = new Bin.Writer();
		for (byte b : HEAD) {
			head.u8(b);
		}
		head.u8(VERSION >>> 8);
		head.u8(VERSION & 0xFF);
		head.string(def.id().toString());
		head.varint(def.cellBlocks());
		head.i64(worldSize);
		head.f64(def.defaultValue());
		head.u8(levels.size());
		head.u8(def.sparse() ? 1 : 0);
		byte[] headBytes = head.toBytes();

		Bin.Writer index = new Bin.Writer();
		List<long[]> entries = new ArrayList<>();
		long pos = headBytes.length;
		try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file), 1 << 16)) {
			out.write(headBytes);
			for (int level = 0; level < levels.size(); level++) {
				TiledField f = levels.get(level);
				for (long key : f.sortedTileKeys()) {
					byte[] packed = pack(f.tileData(key));
					out.write(packed);
					entries.add(new long[] {level, key, pos, packed.length});
					pos += packed.length;
				}
			}
			index.varint(entries.size());
			for (long[] e : entries) {
				index.u8((int) e[0]);
				index.i64(e[1]);
				index.i64(e[2]);
				index.varint(e[3]);
			}
			byte[] idx = index.toBytes();
			out.write(idx);
			ByteBuffer foot = ByteBuffer.allocate(FOOTER);
			foot.putLong(pos);
			foot.putInt(idx.length);
			foot.putInt((int) Crc.of(idx, 0, idx.length));
			foot.put(TAIL);
			out.write(foot.array());
		}
	}

	private static byte[] pack(float[] tile) {
		ByteBuffer raw = ByteBuffer.allocate(tile.length * 4);
		for (float v : tile) {
			raw.putFloat(v);
		}
		Deflater d = new Deflater(Deflater.BEST_SPEED);
		d.setInput(raw.array());
		d.finish();
		byte[] buf = new byte[raw.capacity() + 64];
		int n = d.deflate(buf);
		d.end();
		return java.util.Arrays.copyOf(buf, n);
	}

	/** Opened file for reading. */
	static final class Reader implements AutoCloseable {
		private final RandomAccessFile raf;
		final Meta meta;
		final Map<Key, Entry> index = new HashMap<>();

		Reader(Path file) throws IOException {
			this.raf = new RandomAccessFile(file.toFile(), "r");
			try {
				long len = raf.length();
				if (len < FOOTER + 8) {
					throw new IOException("Field file too short: " + file);
				}
				byte[] foot = new byte[FOOTER];
				raf.seek(len - FOOTER);
				raf.readFully(foot);
				ByteBuffer fb = ByteBuffer.wrap(foot);
				long indexOffset = fb.getLong();
				int indexLen = fb.getInt();
				int crc = fb.getInt();
				for (byte b : TAIL) {
					if (fb.get() != b) {
						throw new IOException("Field file is truncated or corrupted (end marker): " + file);
					}
				}
				if (indexOffset < 0 || indexLen < 0 || indexOffset + indexLen + FOOTER != len) {
					throw new IOException("Field file is truncated or corrupted (index): " + file);
				}
				byte[] idx = new byte[indexLen];
				raf.seek(indexOffset);
				raf.readFully(idx);
				if ((int) Crc.of(idx, 0, idx.length) != crc) {
					throw new IOException("Field file is corrupted (index checksum): " + file);
				}
				Bin.Reader r = new Bin.Reader(idx);
				int count = r.count(11);
				for (int i = 0; i < count; i++) {
					int level = r.u8();
					long key = r.i64();
					long off = r.i64();
					int length = (int) r.varint();
					if (off < 0 || length < 0 || off + length > indexOffset) {
						throw new IOException("Field file has an invalid index entry: " + file);
					}
					index.put(new Key(level, key), new Entry(off, length));
				}
				byte[] head = new byte[(int) Math.min(indexOffset, 4096)];
				raf.seek(0);
				raf.readFully(head);
				Bin.Reader h = new Bin.Reader(head);
				for (byte b : HEAD) {
					if (h.u8() != (b & 0xFF)) {
						throw new IOException("Not a field file: " + file);
					}
				}
				int version = (h.u8() << 8) | h.u8();
				if (version != VERSION) {
					throw new IOException("Field file has version " + version + ", expected " + VERSION);
				}
				Id id = Id.parse(h.string());
				meta = new Meta(id, (int) h.varint(), h.i64(), h.f64(), h.u8(), h.u8() == 1);
			} catch (IOException | RuntimeException e) {
				raf.close();
				throw e instanceof IOException io ? io : new IOException("Field file invalid: " + file + ": " + e.getMessage(), e);
			}
		}

		boolean has(int level, long key) {
			return index.containsKey(new Key(level, key));
		}

		synchronized float[] readTile(int level, long key) throws IOException {
			Entry e = index.get(new Key(level, key));
			if (e == null) {
				return null;
			}
			int cells = meta.tileCells();
			byte[] packed = new byte[e.length()];
			raf.seek(e.offset());
			raf.readFully(packed);
			Inflater inf = new Inflater();
			try {
				inf.setInput(packed);
				byte[] raw = new byte[cells * cells * 4];
				int n = inf.inflate(raw);
				if (n != raw.length) {
					throw new IOException("Tile is too short");
				}
				float[] tile = new float[cells * cells];
				ByteBuffer.wrap(raw).asFloatBuffer().get(tile);
				return tile;
			} catch (DataFormatException ex) {
				throw new IOException("Tile is corrupted", ex);
			} finally {
				inf.end();
			}
		}

		@Override
		public void close() throws IOException {
			raf.close();
		}
	}

	static Comparator<Key> order() {
		return Comparator.comparingInt(Key::level).thenComparingLong(Key::tile);
	}
}
