package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Feature;
import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.ParamValue;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.RawField;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Binaerformat des Plan-Dokuments. Aufbau: Kennung {@code PWPD}, Formatversion (2 Byte), danach Felder aus
 * Tag, Laenge, Inhalt, am Ende eine CRC-32 (4 Byte) ueber alles davor. Unbekannte Tags bleiben beim Laden und Speichern erhalten. Gleicher Inhalt ergibt
 * gleiche Bytes (kanonische Reihenfolge), deshalb taugt der Hash als Pruefsumme.
 */
public final class DocumentCodec {

	/** Hauptversion. Eine andere Hauptversion wird abgelehnt. */
	public static final int FORMAT_VERSION = 1;

	/** Hoechste Schachtelungstiefe von Kindern (Wurzel ist Tiefe 0). */
	public static final int MAX_DEPTH = 16;

	private static final byte[] MAGIC = {'P', 'W', 'P', 'D'};

	// Dokument
	private static final int D_WORLD_SIZE = 1;
	private static final int D_SEED = 2;
	private static final int D_EXTENSION = 3;
	private static final int D_BLOCKED = 4;
	private static final int D_FEATURE = 5;
	private static final int D_DIMENSIONS = 6;

	// Feature
	private static final int F_ID = 1;
	private static final int F_TYPE = 2;
	private static final int F_GEOMETRY = 3;
	private static final int F_VERTICAL = 4;
	private static final int F_PARAM = 5;
	private static final int F_ATTRIBUTE = 6;
	private static final int F_TAG = 7;
	private static final int F_ORIGIN = 8;
	private static final int F_MUST_HAVE = 9;
	private static final int F_CHILD = 10;
	private static final int F_RELATION = 11;

	private DocumentCodec() {
	}

	public static byte[] encode(PlanDocument doc) {
		Bin.Writer w = new Bin.Writer();
		for (byte b : MAGIC) {
			w.u8(b);
		}
		w.u8(FORMAT_VERSION >>> 8);
		w.u8(FORMAT_VERSION & 0xFF);

		Bin.Writer p = new Bin.Writer();
		p.i64(doc.worldSize());
		w.field(D_WORLD_SIZE, p.toBytes());
		p = new Bin.Writer();
		p.i64(doc.seed());
		w.field(D_SEED, p.toBytes());
		if (!doc.dimensions().equals(PlanDocument.Dimensions.DEFAULT)) {
			p = new Bin.Writer();
			p.zigzag(doc.dimensions().minY());
			p.zigzag(doc.dimensions().height());
			p.zigzag(doc.dimensions().seaLevel());
			w.field(D_DIMENSIONS, p.toBytes());
		}
		for (PlanDocument.ExtensionRef e : doc.extensions()) {
			p = new Bin.Writer();
			p.string(e.id().toString());
			p.string(e.version());
			w.field(D_EXTENSION, p.toBytes());
		}
		for (String b : doc.blocked()) {
			p = new Bin.Writer();
			p.string(b);
			w.field(D_BLOCKED, p.toBytes());
		}
		for (Feature f : doc.features()) {
			w.field(D_FEATURE, encodeFeature(f));
		}
		writeUnknown(w, doc.unknown());
		return withTrailer(w.toBytes());
	}

	/** Haengt die CRC-32 ueber alle bisherigen Bytes an. Sie erkennt abgeschnittene und beschaedigte Dateien. */
	static byte[] withTrailer(byte[] body) {
		return Crc.append(body);
	}

	public static PlanDocument decode(byte[] bytes) {
		try {
			return decodeUnchecked(bytes);
		} catch (IllegalArgumentException e) {
			throw new DocumentFormatException("Ungueltiger Inhalt: " + e.getMessage());
		}
	}

	/** SHA-256 ueber die kanonischen Bytes, als Hex. */
	public static String checksum(PlanDocument doc) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encode(doc)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static PlanDocument decodeUnchecked(byte[] bytes) {
		if (bytes.length < 10) {
			throw new DocumentFormatException("Zu kurz fuer ein Plan-Dokument");
		}
		for (int i = 0; i < MAGIC.length; i++) {
			if (bytes[i] != MAGIC[i]) {
				throw new DocumentFormatException("Kein Plan-Dokument (falsche Kennung)");
			}
		}
		int version = ((bytes[4] & 0xFF) << 8) | (bytes[5] & 0xFF);
		if (version != FORMAT_VERSION) {
			throw new DocumentFormatException("Formatversion " + version + " wird nicht unterstuetzt (erwartet " + FORMAT_VERSION + ")");
		}
		if (!Crc.verify(bytes)) {
			throw new DocumentFormatException("Pruefsumme stimmt nicht: Datei ist beschaedigt oder abgeschnitten");
		}
		Bin.Reader r = new Bin.Reader(bytes, 6, bytes.length - 4);
		Long worldSize = null;
		Long seed = null;
		PlanDocument.Dimensions dimensions = PlanDocument.Dimensions.DEFAULT;
		List<PlanDocument.ExtensionRef> extensions = new ArrayList<>();
		List<String> blocked = new ArrayList<>();
		List<Feature> features = new ArrayList<>();
		List<RawField> unknown = new ArrayList<>();
		while (r.hasMore()) {
			int tag = (int) r.varint();
			int len = r.length();
			byte[] payload = r.bytes(len);
			Bin.Reader f = new Bin.Reader(payload);
			switch (tag) {
				case D_WORLD_SIZE -> worldSize = f.i64();
				case D_SEED -> seed = f.i64();
				case D_DIMENSIONS -> dimensions = new PlanDocument.Dimensions((int) f.zigzag(), (int) f.zigzag(), (int) f.zigzag());
				case D_EXTENSION -> extensions.add(new PlanDocument.ExtensionRef(Id.parse(f.string()), f.string()));
				case D_BLOCKED -> blocked.add(f.string());
				case D_FEATURE -> features.add(decodeFeature(payload, 0));
				default -> unknown.add(new RawField(tag, payload));
			}
		}
		if (worldSize == null || seed == null) {
			throw new DocumentFormatException("Weltgroesse oder Seed fehlt");
		}
		return new PlanDocument(worldSize, seed, dimensions, extensions, new java.util.TreeSet<>(blocked), features, unknown);
	}

	// ---- Feature ----

	private static byte[] encodeFeature(Feature f) {
		Bin.Writer w = new Bin.Writer();
		field(w, F_ID, s -> s.string(f.id()));
		field(w, F_TYPE, s -> s.string(f.type().toString()));
		w.field(F_GEOMETRY, encodeGeometry(f.geometry()));
		if (!f.vertical().equals(Feature.Vertical.SURFACE)) {
			field(w, F_VERTICAL, s -> {
				s.u8(f.vertical().mode().ordinal());
				s.f64(f.vertical().min());
				s.f64(f.vertical().max());
			});
		}
		for (Map.Entry<String, ParamValue> e : f.params().entrySet()) {
			field(w, F_PARAM, s -> {
				s.string(e.getKey());
				writeValue(s, e.getValue());
			});
		}
		for (Map.Entry<String, ParamValue> e : f.attributes().entrySet()) {
			field(w, F_ATTRIBUTE, s -> {
				s.string(e.getKey());
				writeValue(s, e.getValue());
			});
		}
		for (String t : f.tags()) {
			field(w, F_TAG, s -> s.string(t));
		}
		if (!f.origin().equals(Feature.Origin.MANUAL)) {
			field(w, F_ORIGIN, s -> {
				s.u8(f.origin().kind().ordinal());
				s.string(f.origin().generator());
			});
		}
		if (f.mustHave()) {
			field(w, F_MUST_HAVE, s -> s.u8(1));
		}
		for (Feature c : f.children()) {
			w.field(F_CHILD, encodeFeature(c));
		}
		for (Feature.Relation rel : f.relations()) {
			field(w, F_RELATION, s -> {
				s.string(rel.role());
				s.string(rel.targetId());
			});
		}
		writeUnknown(w, f.unknown());
		return w.toBytes();
	}

	private static Feature decodeFeature(byte[] bytes, int depth) {
		if (depth > MAX_DEPTH) {
			throw new DocumentFormatException("Schachtelung tiefer als " + MAX_DEPTH);
		}
		Bin.Reader r = new Bin.Reader(bytes);
		String id = null;
		Id type = null;
		Geometry geometry = null;
		Feature.Vertical vertical = Feature.Vertical.SURFACE;
		Map<String, ParamValue> params = new TreeMap<>();
		Map<String, ParamValue> attributes = new TreeMap<>();
		List<String> tags = new ArrayList<>();
		Feature.Origin origin = Feature.Origin.MANUAL;
		boolean mustHave = false;
		List<Feature> children = new ArrayList<>();
		List<Feature.Relation> relations = new ArrayList<>();
		List<RawField> unknown = new ArrayList<>();
		while (r.hasMore()) {
			int tag = (int) r.varint();
			int len = r.length();
			byte[] payload = r.bytes(len);
			Bin.Reader f = new Bin.Reader(payload);
			switch (tag) {
				case F_ID -> id = f.string();
				case F_TYPE -> type = Id.parse(f.string());
				case F_GEOMETRY -> geometry = decodeGeometry(f);
				case F_VERTICAL -> {
					int mode = f.u8();
					Feature.VerticalMode[] modes = Feature.VerticalMode.values();
					if (mode >= modes.length) {
						throw new DocumentFormatException("Unbekannter vertikaler Modus");
					}
					vertical = new Feature.Vertical(modes[mode], f.f64(), f.f64());
				}
				case F_PARAM -> params.put(f.string(), readValue(f));
				case F_ATTRIBUTE -> attributes.put(f.string(), readValue(f));
				case F_TAG -> tags.add(f.string());
				case F_ORIGIN -> {
					int kind = f.u8();
					Feature.OriginKind[] kinds = Feature.OriginKind.values();
					if (kind >= kinds.length) {
						throw new DocumentFormatException("Unbekannte Herkunft");
					}
					origin = new Feature.Origin(kinds[kind], f.string());
				}
				case F_MUST_HAVE -> mustHave = f.u8() != 0;
				case F_CHILD -> children.add(decodeFeature(payload, depth + 1));
				case F_RELATION -> relations.add(new Feature.Relation(f.string(), f.string()));
				default -> unknown.add(new RawField(tag, payload));
			}
		}
		if (id == null || type == null || geometry == null) {
			throw new DocumentFormatException("Feature ohne ID, Typ oder Geometrie");
		}
		return new Feature(id, type, geometry, vertical, new TreeMap<>(params), new TreeMap<>(attributes),
				new java.util.TreeSet<>(tags), origin, mustHave, children, relations, unknown);
	}

	// ---- Geometrie ----

	private static byte[] encodeGeometry(Geometry g) {
		Bin.Writer w = new Bin.Writer();
		switch (g) {
			case Geometry.PointGeom p -> {
				w.u8(0);
				w.f64(p.x());
				w.f64(p.z());
			}
			case Geometry.Polyline l -> {
				w.u8(1);
				w.varint(l.vertices().size());
				for (Geometry.Vertex v : l.vertices()) {
					w.f64(v.x());
					w.f64(v.z());
					w.varint(v.attributes().size());
					for (Map.Entry<String, Double> e : v.attributes().entrySet()) {
						w.string(e.getKey());
						w.f64(e.getValue());
					}
				}
			}
			case Geometry.Polygon pg -> {
				w.u8(2);
				w.varint(pg.ring().size());
				for (Geometry.PointGeom p : pg.ring()) {
					w.f64(p.x());
					w.f64(p.z());
				}
			}
		}
		return w.toBytes();
	}

	private static Geometry decodeGeometry(Bin.Reader r) {
		int kind = r.u8();
		switch (kind) {
			case 0:
				return new Geometry.PointGeom(r.f64(), r.f64());
			case 1: {
				int n = r.count(17);
				List<Geometry.Vertex> vs = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					double x = r.f64();
					double z = r.f64();
					int na = r.count(9);
					Map<String, Double> attrs = new TreeMap<>();
					for (int a = 0; a < na; a++) {
						attrs.put(r.string(), r.f64());
					}
					vs.add(new Geometry.Vertex(x, z, attrs));
				}
				return new Geometry.Polyline(vs);
			}
			case 2: {
				int n = r.count(16);
				List<Geometry.PointGeom> ring = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					ring.add(new Geometry.PointGeom(r.f64(), r.f64()));
				}
				return new Geometry.Polygon(ring);
			}
			default:
				throw new DocumentFormatException("Unbekannte Geometrieart " + kind);
		}
	}

	// ---- Werte ----

	private static void writeValue(Bin.Writer w, ParamValue v) {
		switch (v) {
			case ParamValue.Num n -> {
				w.u8(1);
				w.f64(n.value());
			}
			case ParamValue.Int i -> {
				w.u8(2);
				w.zigzag(i.value());
			}
			case ParamValue.Bool b -> {
				w.u8(3);
				w.u8(b.value() ? 1 : 0);
			}
			case ParamValue.Text t -> {
				w.u8(4);
				w.string(t.value());
			}
			case ParamValue.Choice c -> {
				w.u8(5);
				w.string(c.value());
			}
			case ParamValue.Vec vec -> {
				w.u8(6);
				w.varint(vec.values().size());
				for (double d : vec.values()) {
					w.f64(d);
				}
			}
			case ParamValue.Ref ref -> {
				w.u8(7);
				w.string(ref.featureId());
			}
		}
	}

	private static ParamValue readValue(Bin.Reader r) {
		int kind = r.u8();
		return switch (kind) {
			case 1 -> new ParamValue.Num(r.f64());
			case 2 -> new ParamValue.Int(r.zigzag());
			case 3 -> new ParamValue.Bool(r.u8() != 0);
			case 4 -> new ParamValue.Text(r.string());
			case 5 -> new ParamValue.Choice(r.string());
			case 6 -> {
				int n = r.count(8);
				List<Double> values = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					values.add(r.f64());
				}
				yield new ParamValue.Vec(values);
			}
			case 7 -> new ParamValue.Ref(r.string());
			default -> throw new DocumentFormatException("Unbekannte Wertart " + kind);
		};
	}

	// ---- Hilfen ----

	private interface Body {
		void write(Bin.Writer w);
	}

	private static void field(Bin.Writer w, int tag, Body body) {
		Bin.Writer p = new Bin.Writer();
		body.write(p);
		w.field(tag, p.toBytes());
	}

	/** Unbekannte Felder, stabil nach Tag sortiert, in Ursprungsreihenfolge bei gleichem Tag. */
	private static void writeUnknown(Bin.Writer w, List<RawField> unknown) {
		List<RawField> sorted = new ArrayList<>(unknown);
		sorted.sort(java.util.Comparator.comparingInt(RawField::tag));
		for (RawField u : sorted) {
			w.field(u.tag(), u.data());
		}
	}
}
