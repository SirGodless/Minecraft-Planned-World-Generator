package io.github.sirgodless.plannedworld.core.document;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import io.github.sirgodless.plannedworld.api.model.RawField;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.core.util.Bin;
import io.github.sirgodless.plannedworld.core.util.Crc;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Binary format of the plan document. Layout: magic {@code PWPD}, format version (2 bytes), then fields made of
 * tag, length, content, and at the end a CRC-32 (4 bytes) over everything before. Unknown tags are kept when loading and saving. Equal content gives
 * equal bytes (canonical order), which is why the hash works as a checksum.
 */
public final class DocumentCodec {

	/** Major version. A different major version is rejected. */
	public static final int FORMAT_VERSION = 1;

	/** Maximum nesting depth of children (the root has depth 0). */
	public static final int MAX_DEPTH = 16;

	private static final byte[] MAGIC = {'P', 'W', 'P', 'D'};

	// document
	private static final int D_WORLD_SIZE = 1;
	private static final int D_SEED = 2;
	private static final int D_EXTENSION = 3;
	private static final int D_BLOCKED = 4;
	private static final int D_FEATURE = 5;
	private static final int D_DIMENSIONS = 6;
	private static final int D_RANDOM = 7;

	// feature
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
	private static final int F_CONDITION = 12;
	private static final int F_WANT = 13;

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
		if (doc.random()) {
			w.field(D_RANDOM, new byte[] {1}); // written only when on: documents without random mode keep their bytes
		}
		for (Feature f : doc.features()) {
			w.field(D_FEATURE, encodeFeature(f));
		}
		writeUnknown(w, doc.unknown());
		return withTrailer(w.toBytes());
	}

	/** Appends the CRC-32 over all bytes so far. It detects truncated and corrupted files. */
	static byte[] withTrailer(byte[] body) {
		return Crc.append(body);
	}

	public static PlanDocument decode(byte[] bytes) {
		try {
			return decodeUnchecked(bytes);
		} catch (IllegalArgumentException e) {
			throw new DocumentFormatException("Invalid content: " + e.getMessage());
		}
	}

	/** SHA-256 over the canonical bytes, as hex. */
	public static String checksum(PlanDocument doc) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encode(doc)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static PlanDocument decodeUnchecked(byte[] bytes) {
		if (bytes.length < 10) {
			throw new DocumentFormatException("Too short for a plan document");
		}
		for (int i = 0; i < MAGIC.length; i++) {
			if (bytes[i] != MAGIC[i]) {
				throw new DocumentFormatException("Not a plan document (wrong magic)");
			}
		}
		int version = ((bytes[4] & 0xFF) << 8) | (bytes[5] & 0xFF);
		if (version != FORMAT_VERSION) {
			throw new DocumentFormatException("Format version " + version + " is not supported (expected " + FORMAT_VERSION + ")");
		}
		if (!Crc.verify(bytes)) {
			throw new DocumentFormatException("Checksum mismatch: file is corrupted or truncated");
		}
		Bin.Reader r = new Bin.Reader(bytes, 6, bytes.length - 4);
		Long worldSize = null;
		Long seed = null;
		PlanDocument.Dimensions dimensions = PlanDocument.Dimensions.DEFAULT;
		List<PlanDocument.ExtensionRef> extensions = new ArrayList<>();
		List<String> blocked = new ArrayList<>();
		boolean random = false;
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
				case D_RANDOM -> random = f.u8() != 0;
				case D_FEATURE -> features.add(decodeFeature(payload, 0));
				default -> unknown.add(new RawField(tag, payload));
			}
		}
		if (worldSize == null || seed == null) {
			throw new DocumentFormatException("World size or seed missing");
		}
		return new PlanDocument(worldSize, seed, dimensions, extensions, new java.util.TreeSet<>(blocked), random, features, unknown);
	}

	// ---- feature ----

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
		for (ConditionSpec c : f.conditions()) {
			w.field(F_CONDITION, encodeCondition(c, 0));
		}
		for (WantSpec want : f.wants()) {
			field(w, F_WANT, s -> {
				s.string(want.target());
				s.varint(want.min());
				s.varint(want.max() == WantSpec.UNLIMITED ? 0 : (long) want.max() + 1);
				s.f64(want.chance());
				s.u8(want.required() ? 1 : 0);
			});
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
			throw new DocumentFormatException("Nesting deeper than " + MAX_DEPTH);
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
		List<ConditionSpec> conditions = new ArrayList<>();
		List<WantSpec> wants = new ArrayList<>();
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
						throw new DocumentFormatException("Unknown vertical mode");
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
						throw new DocumentFormatException("Unknown origin");
					}
					origin = new Feature.Origin(kinds[kind], f.string());
				}
				case F_MUST_HAVE -> mustHave = f.u8() != 0;
				case F_CONDITION -> conditions.add(decodeCondition(f, 0));
				case F_WANT -> {
					String target = f.string();
					long min = f.varint();
					long maxCode = f.varint();
					double chance = f.f64();
					boolean required = f.u8() != 0;
					try {
						wants.add(new WantSpec(target, (int) min, maxCode == 0 ? WantSpec.UNLIMITED : (int) (maxCode - 1), chance, required));
					} catch (IllegalArgumentException e) {
						throw new DocumentFormatException("Invalid want: " + e.getMessage());
					}
				}
				case F_CHILD -> children.add(decodeFeature(payload, depth + 1));
				case F_RELATION -> relations.add(new Feature.Relation(f.string(), f.string()));
				default -> unknown.add(new RawField(tag, payload));
			}
		}
		if (id == null || type == null || geometry == null) {
			throw new DocumentFormatException("Feature without ID, type or geometry");
		}
		return new Feature(id, type, geometry, vertical, new TreeMap<>(params), new TreeMap<>(attributes),
				new java.util.TreeSet<>(tags), origin, mustHave, conditions, wants, children, relations, unknown);
	}

	// ---- conditions ----

	private static void writeCondition(Bin.Writer w, ConditionSpec c, int depth) {
		w.string(c.type().toString());
		w.varint(c.params().size());
		for (Map.Entry<String, ParamValue> e : c.params().entrySet()) {
			w.string(e.getKey());
			writeValue(w, e.getValue());
		}
		w.varint(c.children().size());
		for (ConditionSpec child : c.children()) {
			writeCondition(w, child, depth + 1);
		}
	}

	private static byte[] encodeCondition(ConditionSpec c, int depth) {
		Bin.Writer w = new Bin.Writer();
		writeCondition(w, c, depth);
		return w.toBytes();
	}

	private static ConditionSpec decodeCondition(Bin.Reader r, int depth) {
		if (depth > MAX_DEPTH) {
			throw new DocumentFormatException("Conditions nested deeper than " + MAX_DEPTH);
		}
		Id type = Id.parse(r.string());
		int np = r.count(2);
		Map<String, ParamValue> params = new TreeMap<>();
		for (int i = 0; i < np; i++) {
			params.put(r.string(), readValue(r));
		}
		int nc = r.count(2);
		List<ConditionSpec> children = new ArrayList<>(nc);
		for (int i = 0; i < nc; i++) {
			children.add(decodeCondition(r, depth + 1));
		}
		return new ConditionSpec(type, new TreeMap<>(params), children);
	}

	// ---- geometry ----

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
				// Kind 2: plain outline; kind 3: outline with the definition of a plot shape
				w.u8(pg.shape() == null ? 2 : 3);
				w.varint(pg.ring().size());
				for (Geometry.PointGeom p : pg.ring()) {
					w.f64(p.x());
					w.f64(p.z());
				}
				if (pg.shape() != null) {
					encodeShape(w, pg.shape());
				}
			}
		}
		return w.toBytes();
	}

	private static void encodeShape(Bin.Writer w, PlotShape s) {
		switch (s) {
			case PlotShape.Circle c -> {
				w.u8(0);
				w.f64(c.x());
				w.f64(c.z());
				w.f64(c.radius());
			}
			case PlotShape.Rect q -> {
				w.u8(1);
				w.f64(q.x());
				w.f64(q.z());
				w.f64(q.width());
				w.f64(q.depth());
				w.f64(q.rotation());
			}
			case PlotShape.Path p -> {
				w.u8(2);
				w.varint(p.points().size());
				for (Geometry.PointGeom g : p.points()) {
					w.f64(g.x());
					w.f64(g.z());
				}
			}
			case PlotShape.Blob b -> {
				w.u8(3);
				w.f64(b.x());
				w.f64(b.z());
				w.f64(b.speed());
				w.i64(b.seed());
				w.f64(b.size());
			}
		}
	}

	private static PlotShape decodeShape(Bin.Reader r) {
		int kind = r.u8();
		try {
			switch (kind) {
				case 0:
					return new PlotShape.Circle(r.f64(), r.f64(), r.f64());
				case 1:
					return new PlotShape.Rect(r.f64(), r.f64(), r.f64(), r.f64(), r.f64());
				case 2: {
					int n = r.count(16);
					List<Geometry.PointGeom> points = new ArrayList<>(n);
					for (int i = 0; i < n; i++) {
						points.add(new Geometry.PointGeom(r.f64(), r.f64()));
					}
					return new PlotShape.Path(points);
				}
				case 3:
					return new PlotShape.Blob(r.f64(), r.f64(), r.f64(), r.i64(), r.f64());
				default:
					throw new DocumentFormatException("Unknown plot shape " + kind);
			}
		} catch (IllegalArgumentException e) {
			throw new DocumentFormatException("Invalid plot shape: " + e.getMessage());
		}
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
			case 2:
			case 3: {
				int n = r.count(16);
				List<Geometry.PointGeom> ring = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					ring.add(new Geometry.PointGeom(r.f64(), r.f64()));
				}
				return new Geometry.Polygon(ring, kind == 3 ? decodeShape(r) : null);
			}
			default:
				throw new DocumentFormatException("Unknown geometry kind " + kind);
		}
	}

	// ---- values ----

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
			default -> throw new DocumentFormatException("Unknown value kind " + kind);
		};
	}

	// ---- helpers ----

	private interface Body {
		void write(Bin.Writer w);
	}

	private static void field(Bin.Writer w, int tag, Body body) {
		Bin.Writer p = new Bin.Writer();
		body.write(p);
		w.field(tag, p.toBytes());
	}

	/** Unknown fields, stably sorted by tag, in original order for equal tags. */
	private static void writeUnknown(Bin.Writer w, List<RawField> unknown) {
		List<RawField> sorted = new ArrayList<>(unknown);
		sorted.sort(java.util.Comparator.comparingInt(RawField::tag));
		for (RawField u : sorted) {
			w.field(u.tag(), u.data());
		}
	}
}
