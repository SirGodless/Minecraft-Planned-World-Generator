package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Feature;
import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.ParamValue;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Textformat des Plan-Dokuments fuer Fehlersuche, Tests und die Zeit vor dem Editor (Entwurf, Abschnitt 16,
 * Punkt 16). Das Speicherformat bleibt das Binaerformat. Der Text kennt keine Kinder und keine unbekannten Felder.
 *
 * <pre>
 * # Kommentar
 * world size=16384 seed=3 min_y=-64 height=384 sea_level=63
 * extension plannedworld:base 0.3.0
 * block plannedworld:hill
 * feature r1 plannedworld:river [generated=<i>Generator</i>] [must_have]
 *   param depth=3
 *   line
 *   v -100 0 width=8
 *   v 200 50
 * feature h1 plannedworld:hill
 *   param height=60
 *   at 100 200
 * feature l1 plannedworld:lake
 *   area
 *   v 0 0
 *   v 10 0
 *   v 10 10
 * </pre>
 */
public final class DocumentText {

	private DocumentText() {
	}

	private enum Kind { POINT, LINE, AREA }

	/** Liest ein Dokument. Mit Registry werden Parameter nach ihrem Schema typisiert, sonst nach ihrer Schreibweise. */
	public static PlanDocument parse(String text, long defaultSeed, ExtensionRegistry reg) {
		long size = 16384;
		long seed = defaultSeed;
		PlanDocument.Dimensions dims = PlanDocument.Dimensions.DEFAULT;
		List<PlanDocument.ExtensionRef> exts = new ArrayList<>();
		TreeSet<String> blocked = new TreeSet<>();
		List<Feature> features = new ArrayList<>();
		java.util.Set<String> ids = new java.util.HashSet<>();

		Builder cur = null;
		String[] lines = text.split("\\R", -1);
		for (int n = 1; n <= lines.length; n++) {
			String line = lines[n - 1];
			int hash = line.indexOf('#');
			if (hash >= 0) {
				line = line.substring(0, hash);
			}
			line = line.strip();
			if (line.isEmpty()) {
				continue;
			}
			String[] t = line.split("\\s+");
			try {
				switch (t[0]) {
					case "world" -> {
						Map<String, String> kv = keyValues(t, 1, n);
						size = longOf(kv.getOrDefault("size", Long.toString(size)), n);
						seed = longOf(kv.getOrDefault("seed", Long.toString(seed)), n);
						dims = new PlanDocument.Dimensions(
								(int) longOf(kv.getOrDefault("min_y", Integer.toString(dims.minY())), n),
								(int) longOf(kv.getOrDefault("height", Integer.toString(dims.height())), n),
								(int) longOf(kv.getOrDefault("sea_level", Integer.toString(dims.seaLevel())), n));
					}
					case "extension" -> {
						need(t.length == 3, n, "extension <id> <version>");
						exts.add(new PlanDocument.ExtensionRef(Id.parse(t[1]), t[2]));
					}
					case "block" -> {
						need(t.length == 2, n, "block <typ-oder-namespace>");
						blocked.add(t[1]);
					}
					case "feature" -> {
						if (cur != null) {
							features.add(cur.build(n));
						}
						need(t.length >= 3, n, "feature <id> <typ> [generated=<generator>] [must_have]");
						if (!ids.add(t[1])) {
							throw new DocumentTextException(n, "Feature-ID doppelt: " + t[1]);
						}
						cur = new Builder(t[1], Id.parse(t[2]), reg == null ? Optional.empty() : reg.type(Id.parse(t[2])));
						for (int i = 3; i < t.length; i++) {
							if (t[i].equals("must_have")) {
								cur.mustHave = true;
							} else if (t[i].startsWith("generated=")) {
								cur.generator = t[i].substring("generated=".length());
							} else {
								throw new DocumentTextException(n, "Unbekannte Angabe: " + t[i]);
							}
						}
					}
					case "param" -> {
						need(cur != null && t.length >= 2, n, "param <name>=<wert> nach einem feature");
						int eq = line.indexOf('=');
						need(eq > 0, n, "param <name>=<wert>");
						String name = line.substring("param".length(), eq).strip();
						String value = line.substring(eq + 1).strip();
						cur.params.put(name, cur.typed(name, value, n));
					}
					case "at" -> {
						need(cur != null && t.length == 3, n, "at <x> <z> nach einem feature");
						cur.geometry(Kind.POINT, n);
						cur.vertices.add(new double[] {doubleOf(t[1], n), doubleOf(t[2], n)});
					}
					case "line" -> {
						need(cur != null && t.length == 1, n, "line nach einem feature");
						cur.geometry(Kind.LINE, n);
					}
					case "area" -> {
						need(cur != null && t.length == 1, n, "area nach einem feature");
						cur.geometry(Kind.AREA, n);
					}
					case "v" -> {
						need(cur != null && t.length >= 3 && cur.kind != null && cur.kind != Kind.POINT, n, "v <x> <z> [name=wert ...] nach line oder area");
						cur.vertices.add(new double[] {doubleOf(t[1], n), doubleOf(t[2], n)});
						Map<String, Double> attrs = new TreeMap<>();
						for (Map.Entry<String, String> e : keyValues(t, 3, n).entrySet()) {
							attrs.put(e.getKey(), doubleOf(e.getValue(), n));
						}
						cur.vertexAttrs.add(attrs);
					}
					default -> throw new DocumentTextException(n, "Unbekannter Befehl: " + t[0]);
				}
			} catch (IllegalArgumentException e) {
				throw new DocumentTextException(n, e.getMessage());
			}
		}
		if (cur != null) {
			features.add(cur.build(lines.length));
		}
		PlanDocument doc = new PlanDocument(size, seed, dims, exts, blocked, features, List.of());
		return doc;
	}

	private static void need(boolean ok, int line, String usage) {
		if (!ok) {
			throw new DocumentTextException(line, "Erwartet: " + usage);
		}
	}

	private static Map<String, String> keyValues(String[] t, int from, int line) {
		Map<String, String> kv = new LinkedHashMap<>();
		for (int i = from; i < t.length; i++) {
			int eq = t[i].indexOf('=');
			if (eq <= 0) {
				throw new DocumentTextException(line, "Erwartet name=wert, gefunden: " + t[i]);
			}
			kv.put(t[i].substring(0, eq), t[i].substring(eq + 1));
		}
		return kv;
	}

	private static long longOf(String s, int line) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			throw new DocumentTextException(line, "Ganzzahl erwartet: " + s);
		}
	}

	private static double doubleOf(String s, int line) {
		try {
			double d = Double.parseDouble(s);
			if (!Double.isFinite(d)) {
				throw new NumberFormatException();
			}
			return d;
		} catch (NumberFormatException e) {
			throw new DocumentTextException(line, "Zahl erwartet: " + s);
		}
	}

	private static final class Builder {
		final String id;
		final Id type;
		final Optional<FeatureType> schema;
		boolean mustHave;
		String generator;
		Kind kind;
		final TreeMap<String, ParamValue> params = new TreeMap<>();
		final List<double[]> vertices = new ArrayList<>();
		final List<Map<String, Double>> vertexAttrs = new ArrayList<>();

		Builder(String id, Id type, Optional<FeatureType> schema) {
			this.id = id;
			this.type = type;
			this.schema = schema;
		}

		void geometry(Kind k, int line) {
			if (kind != null) {
				throw new DocumentTextException(line, "Geometrie schon festgelegt");
			}
			kind = k;
		}

		ParamValue typed(String name, String value, int line) {
			if (schema.isPresent()) {
				for (FeatureType.ParamSpec p : schema.get().params()) {
					if (p.name().equals(name)) {
						return switch (p.kind()) {
							case NUMBER -> new ParamValue.Num(doubleOf(value, line));
							case INTEGER -> new ParamValue.Int(longOf(value, line));
							case BOOLEAN -> new ParamValue.Bool(Boolean.parseBoolean(value));
							case TEXT -> new ParamValue.Text(unquote(value));
							case CHOICE -> new ParamValue.Choice(value);
							case VECTOR -> {
								List<Double> v = new ArrayList<>();
								for (String s : value.split(",")) {
									v.add(doubleOf(s.strip(), line));
								}
								yield new ParamValue.Vec(v);
							}
							case REFERENCE -> new ParamValue.Ref(value);
						};
					}
				}
			}
			// ohne Schema: nach Schreibweise
			if (value.equals("true") || value.equals("false")) {
				return new ParamValue.Bool(Boolean.parseBoolean(value));
			}
			if (value.startsWith("\"")) {
				return new ParamValue.Text(unquote(value));
			}
			try {
				return new ParamValue.Int(Long.parseLong(value));
			} catch (NumberFormatException ignored) {
				// weiter
			}
			try {
				return new ParamValue.Num(Double.parseDouble(value));
			} catch (NumberFormatException ignored) {
				return new ParamValue.Choice(value);
			}
		}

		Feature build(int line) {
			if (kind == null) {
				throw new DocumentTextException(line, "Feature " + id + " hat keine Geometrie (at, line oder area)");
			}
			Geometry g;
			switch (kind) {
				case POINT -> {
					if (vertices.size() != 1) {
						throw new DocumentTextException(line, "Feature " + id + ": at braucht genau einen Punkt");
					}
					g = new Geometry.PointGeom(vertices.get(0)[0], vertices.get(0)[1]);
				}
				case LINE -> {
					if (vertices.size() < 2) {
						throw new DocumentTextException(line, "Feature " + id + ": line braucht mindestens zwei Punkte");
					}
					List<Geometry.Vertex> v = new ArrayList<>();
					for (int i = 0; i < vertices.size(); i++) {
						v.add(new Geometry.Vertex(vertices.get(i)[0], vertices.get(i)[1], vertexAttrs.get(i)));
					}
					g = new Geometry.Polyline(v);
				}
				default -> {
					if (vertices.size() < 3) {
						throw new DocumentTextException(line, "Feature " + id + ": area braucht mindestens drei Punkte");
					}
					List<Geometry.PointGeom> r = new ArrayList<>();
					for (double[] p : vertices) {
						r.add(new Geometry.PointGeom(p[0], p[1]));
					}
					g = new Geometry.Polygon(r);
				}
			}
			Feature f = Feature.create(id, type, g).withParams(params).withMustHave(mustHave);
			if (generator != null) {
				f = f.withOrigin(Feature.Origin.generated(generator));
			}
			return f;
		}
	}

	private static String unquote(String s) {
		return s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
	}

	/** Schreibt ein Dokument im Textformat. Kinder sind nicht darstellbar. */
	public static String export(PlanDocument doc) {
		StringBuilder sb = new StringBuilder();
		sb.append("world size=").append(doc.worldSize()).append(" seed=").append(doc.seed())
				.append(" min_y=").append(doc.dimensions().minY()).append(" height=").append(doc.dimensions().height())
				.append(" sea_level=").append(doc.dimensions().seaLevel()).append('\n');
		for (PlanDocument.ExtensionRef e : doc.extensions()) {
			sb.append("extension ").append(e.id()).append(' ').append(e.version()).append('\n');
		}
		for (String b : doc.blocked()) {
			sb.append("block ").append(b).append('\n');
		}
		for (Feature f : doc.features()) {
			if (!f.children().isEmpty() || !f.relations().isEmpty()) {
				throw new UnsupportedOperationException("Textformat kennt keine Kinder und Verweise: " + f.id());
			}
			sb.append("feature ").append(f.id()).append(' ').append(f.type());
			if (f.origin().kind() == Feature.OriginKind.GENERATED) {
				sb.append(" generated=").append(f.origin().generator());
			}
			if (f.mustHave()) {
				sb.append(" must_have");
			}
			sb.append('\n');
			for (Map.Entry<String, ParamValue> p : f.params().entrySet()) {
				sb.append("  param ").append(p.getKey()).append('=').append(value(p.getValue())).append('\n');
			}
			switch (f.geometry()) {
				case Geometry.PointGeom p -> sb.append("  at ").append(num(p.x())).append(' ').append(num(p.z())).append('\n');
				case Geometry.Polyline l -> {
					sb.append("  line\n");
					for (Geometry.Vertex v : l.vertices()) {
						sb.append("  v ").append(num(v.x())).append(' ').append(num(v.z()));
						for (Map.Entry<String, Double> a : new TreeMap<>(v.attributes()).entrySet()) {
							sb.append(' ').append(a.getKey()).append('=').append(num(a.getValue()));
						}
						sb.append('\n');
					}
				}
				case Geometry.Polygon pg -> {
					sb.append("  area\n");
					for (Geometry.PointGeom p : pg.ring()) {
						sb.append("  v ").append(num(p.x())).append(' ').append(num(p.z())).append('\n');
					}
				}
			}
		}
		return sb.toString();
	}

	private static String num(double d) {
		return d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : Double.toString(d);
	}

	private static String value(ParamValue v) {
		return switch (v) {
			case ParamValue.Num n -> num(n.value());
			case ParamValue.Int i -> Long.toString(i.value());
			case ParamValue.Bool b -> Boolean.toString(b.value());
			case ParamValue.Text t -> "\"" + t.value() + "\"";
			case ParamValue.Choice c -> c.value();
			case ParamValue.Vec vec -> String.join(",", vec.values().stream().map(DocumentText::num).toList());
			case ParamValue.Ref r -> r.featureId();
		};
	}
}
