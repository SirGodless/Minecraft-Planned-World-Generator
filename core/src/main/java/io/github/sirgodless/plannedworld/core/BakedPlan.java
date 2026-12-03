package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.core.terrain.FieldSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Gebackener Plan auf der Platte, geoeffnet zum Lesen. Kacheln werden bei Bedarf geladen und in einem
 * LRU-Zwischenspeicher gehalten. Thread-sicher.
 */
public final class BakedPlan implements FieldSource, AutoCloseable {

	private record CacheKey(int field, int level, long tile) {
	}

	private record Open(FieldFile.Reader reader, int cellBlocks, double defaultValue, int levels, int tileCells) {
	}

	private final Path dir;
	private final PlanDocument document;
	private final PlanBaker.Manifest manifest;
	private final TreeMap<Id, Integer> fieldIndex = new TreeMap<>();
	private final List<Open> files = new ArrayList<>();
	private final Map<CacheKey, float[]> cache;
	private final long worldSize;

	private BakedPlan(Path dir, PlanDocument doc, PlanBaker.Manifest manifest, int cacheTiles) {
		this.dir = dir;
		this.document = doc;
		this.manifest = manifest;
		this.worldSize = doc.worldSize();
		this.cache = new LinkedHashMap<>(64, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<CacheKey, float[]> e) {
				return size() > cacheTiles;
			}
		};
	}

	/** Oeffnet und prueft einen gebackenen Plan (Kennungen, Pruefsummen von Verzeichnis, Dokument und Index). */
	public static BakedPlan open(Path dir, int cacheTiles) {
		BakedPlan plan = null;
		try {
			PlanBaker.Manifest m = PlanBaker.Manifest.decode(Files.readAllBytes(dir.resolve(PlanBaker.MANIFEST)));
			PlanDocument doc = DocumentCodec.decode(Files.readAllBytes(dir.resolve(PlanBaker.DOCUMENT)));
			if (!DocumentCodec.checksum(doc).equals(m.documentChecksum())) {
				throw new BakeException(LocalizedText.of("bake.error.checksum_document", dir.toString()));
			}
			plan = new BakedPlan(dir, doc, m, Math.max(8, cacheTiles));
			for (int i = 0; i < m.fieldIds().size(); i++) {
				FieldFile.Reader r = new FieldFile.Reader(dir.resolve(PlanBaker.FIELDS_DIR).resolve(m.fileNames().get(i)));
				Id id = Id.parse(m.fieldIds().get(i));
				if (!r.meta.id().equals(id) || r.meta.worldSize() != doc.worldSize()) {
					r.close();
					throw new BakeException(LocalizedText.of("bake.error.mismatch", dir.toString()));
				}
				plan.files.add(new Open(r, r.meta.cellBlocks(), r.meta.defaultValue(), r.meta.levels(), r.meta.tileCells()));
				plan.fieldIndex.put(id, i);
			}
			return plan;
		} catch (IOException | DocumentFormatException e) {
			if (plan != null) {
				plan.close();
			}
			throw new BakeException(LocalizedText.of("bake.error.unreadable", dir.toString(), String.valueOf(e.getMessage())), e);
		} catch (RuntimeException e) {
			if (plan != null) {
				plan.close();
			}
			throw e;
		}
	}

	public PlanDocument document() {
		return document;
	}

	public Path dir() {
		return dir;
	}

	public String documentChecksum() {
		return manifest.documentChecksum();
	}

	public String fieldsChecksum() {
		return manifest.fieldsChecksum();
	}

	public boolean hasField(Id id) {
		return fieldIndex.containsKey(id);
	}

	public int levels(Id id) {
		return files.get(index(id)).levels();
	}

	private int index(Id id) {
		Integer i = fieldIndex.get(id);
		if (i == null) {
			throw new IllegalArgumentException("Feld nicht im Plan: " + id);
		}
		return i;
	}

	/** Bilinear auf Stufe 0. */
	@Override
	public double sample(Id field, double x, double z) {
		return sampleLevel(field, 0, x, z);
	}

	/** Bilinear auf einer Pyramidenstufe (0 = volle Aufloesung). */
	public double sampleLevel(Id field, int level, double x, double z) {
		int fi = index(field);
		Open o = files.get(fi);
		if (level < 0 || level >= o.levels()) {
			throw new IllegalArgumentException("Stufe " + level + " gibt es nicht");
		}
		int cell = o.cellBlocks() << level;
		double fx = (x + worldSize / 2.0) / cell - 0.5;
		double fz = (z + worldSize / 2.0) / cell - 0.5;
		int x0 = (int) Math.floor(fx);
		int z0 = (int) Math.floor(fz);
		double tx = fx - x0;
		double tz = fz - z0;
		double a = cell(fi, level, x0, z0, cell);
		double b = cell(fi, level, x0 + 1, z0, cell);
		double c = cell(fi, level, x0, z0 + 1, cell);
		double d = cell(fi, level, x0 + 1, z0 + 1, cell);
		return (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
	}

	/** Wert der Zelle an einer Weltposition ohne Interpolation (Stufe 0). */
	@Override
	public double nearest(Id field, double x, double z) {
		int fi = index(field);
		int cb = files.get(fi).cellBlocks();
		return cell(fi, 0, (int) Math.floor((x + worldSize / 2.0) / cb), (int) Math.floor((z + worldSize / 2.0) / cb), cb);
	}

	private double cell(int fi, int level, int cx, int cz, int cellBlocks) {
		long side = (worldSize + cellBlocks - 1) / cellBlocks;
		Open o = files.get(fi);
		if (cx < 0 || cz < 0 || cx >= side || cz >= side) {
			return o.defaultValue();
		}
		int tc = o.tileCells();
		long key = TiledField.tileKey(cx / tc, cz / tc);
		if (!o.reader().has(level, key)) {
			return o.defaultValue(); // Kachel gibt es nicht: ohne Sperre und ohne Zwischenspeicher
		}
		float[] t = tile(fi, level, key);
		return t == null ? o.defaultValue() : t[(cz % tc) * tc + (cx % tc)];
	}

	private float[] tile(int fi, int level, long key) {
		CacheKey ck = new CacheKey(fi, level, key);
		synchronized (cache) {
			float[] t = cache.get(ck);
			if (t != null) {
				return t;
			}
		}
		float[] loaded;
		try {
			loaded = files.get(fi).reader().readTile(level, key);
		} catch (IOException e) {
			throw new BakeException(LocalizedText.of("bake.error.unreadable", dir.toString(), String.valueOf(e.getMessage())), e);
		}
		if (loaded != null) {
			synchronized (cache) {
				cache.put(ck, loaded);
			}
		}
		return loaded;
	}

	/**
	 * Liest alle Kacheln der Stufe 0 neu und vergleicht die Feld-Pruefsumme mit dem Verzeichnis. Teuer;
	 * fuer Tests und das Pruefwerkzeug, nicht fuers Laden.
	 */
	public boolean verifyDeep(ExtensionRegistry reg) {
		TreeMap<Id, TiledField> fields = new TreeMap<>();
		try {
			for (Map.Entry<Id, Integer> e : fieldIndex.entrySet()) {
				FieldDef def = reg.field(e.getKey()).orElseThrow();
				TiledField f = new TiledField(def, worldSize, 1);
				FieldFile.Reader r = files.get(e.getValue()).reader();
				for (Map.Entry<FieldFile.Key, FieldFile.Entry> en : r.index.entrySet()) {
					if (en.getKey().level() == 0) {
						f.putTile(en.getKey().tile(), r.readTile(0, en.getKey().tile()));
					}
				}
				fields.put(e.getKey(), f);
			}
		} catch (IOException ex) {
			return false;
		}
		PlanResult pr = new PlanResult(fields, List.of(), List.of(), null, manifest.documentChecksum());
		return pr.fieldsChecksum().equals(manifest.fieldsChecksum());
	}

	@Override
	public void close() {
		for (Open o : files) {
			try {
				o.reader().close();
			} catch (IOException ignored) {
				// nichts zu tun
			}
		}
		files.clear();
	}
}
