package io.github.sirgodless.plannedworld.core.document;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.core.condition.CoreConditions;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Text format of the plan document for debugging, tests and the time before the editor (design doc, section 16,
 * item 16). The storage format remains the binary format. The text has no unknown fields and no references.
 * A child names its parent with {@code in=<id>} (the parent comes first) and lies relative to the anchor of the parent;
 * features with an area or a plot shape (see below) always use world coordinates.
 * {@code condition} and {@code want} lines belong to the feature above them. The combinations {@code plannedworld:all},
 * {@code plannedworld:any} and {@code plannedworld:not} open a block that {@code end} closes.
 *
 * <pre>
 * # comment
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
 * feature v1 plannedworld:village
 *   at 500 500
 *   condition plannedworld:near_water max_distance=80
 * feature s1 plannedworld:smith in=v1 generated=hand
 *   at 20 -10
 *   condition plannedworld:any
 *     condition plannedworld:height_range min=60
 *     condition plannedworld:temperature_range max=0.3
 *   end
 *   want plannedworld:market min=1 required   (or: want tag:farm:grain count=3 | min=1 max=2 chance=0.5 | max=unlimited)
 * feature l1 plannedworld:lake
 *   area
 *   v 0 0
 *   v 10 0
 *   v 10 10
 * feature p1 plannedworld:coast_plot in=l1
 *   circle 100 200 r=60                  (or: rect X Z w= d= [rot=], path + v lines, blob X Z [speed=] [seed=] size=)
 * </pre>
 */
public final class DocumentText {

	private DocumentText() {
	}

	private enum Kind { POINT, LINE, AREA, PATH, SHAPE }

	/** Reads a document. With a registry, parameters are typed by their schema, otherwise by their spelling. */
	public static PlanDocument parse(String text, long defaultSeed, ExtensionRegistry reg) {
		long size = 16384;
		long seed = defaultSeed;
		PlanDocument.Dimensions dims = PlanDocument.Dimensions.DEFAULT;
		List<PlanDocument.ExtensionRef> exts = new ArrayList<>();
		TreeSet<String> blocked = new TreeSet<>();
		boolean random = false;
		List<Builder> builders = new ArrayList<>();
		java.util.Map<String, Builder> byId = new java.util.HashMap<>();
		java.util.ArrayDeque<CondBuilder> open = new java.util.ArrayDeque<>();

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
					case "random" -> {
						need(t.length == 2 && (t[1].equals("on") || t[1].equals("off")), n, "random on|off");
						random = t[1].equals("on");
					}
					case "block" -> {
						need(t.length == 2, n, "block <type-or-namespace>");
						blocked.add(t[1]);
					}
					case "feature" -> {
						need(open.isEmpty(), n, "end for the open condition block before the next feature");
						need(t.length >= 3, n, "feature <id> <type> [in=<parent>] [generated=<generator>] [must_have]");
						if (byId.containsKey(t[1])) {
							throw new DocumentTextException(n, "Duplicate feature ID: " + t[1]);
						}
						cur = new Builder(t[1], Id.parse(t[2]), reg == null ? Optional.empty() : reg.type(Id.parse(t[2])), n);
						builders.add(cur);
						byId.put(t[1], cur);
						for (int i = 3; i < t.length; i++) {
							if (t[i].equals("must_have")) {
								cur.mustHave = true;
							} else if (t[i].startsWith("generated=")) {
								cur.generator = t[i].substring("generated=".length());
							} else if (t[i].startsWith("in=")) {
								cur.parent = t[i].substring("in=".length());
								if (!byId.containsKey(cur.parent) || cur.parent.equals(t[1])) {
									throw new DocumentTextException(n, "The parent " + cur.parent + " has to be defined before its child " + t[1]);
								}
							} else {
								throw new DocumentTextException(n, "Unknown argument: " + t[i]);
							}
						}
					}
					case "param" -> {
						need(cur != null && t.length >= 2, n, "param <name>=<value> after a feature");
						int eq = line.indexOf('=');
						need(eq > 0, n, "param <name>=<value>");
						String name = line.substring("param".length(), eq).strip();
						String value = line.substring(eq + 1).strip();
						cur.params.put(name, cur.typed(name, value, n));
					}
					case "at" -> {
						need(cur != null && t.length == 3, n, "at <x> <z> after a feature");
						cur.geometry(Kind.POINT, n);
						cur.vertices.add(new double[] {doubleOf(t[1], n), doubleOf(t[2], n)});
					}
					case "line" -> {
						need(cur != null && t.length == 1, n, "line after a feature");
						cur.geometry(Kind.LINE, n);
					}
					case "area" -> {
						need(cur != null && t.length == 1, n, "area after a feature");
						cur.geometry(Kind.AREA, n);
					}
					case "circle" -> {
						need(cur != null && t.length >= 4, n, "circle <x> <z> r=<radius> after a feature");
						Map<String, String> kv = shapeValues(t, 3, n, "r");
						cur.shape(new PlotShape.Circle(doubleOf(t[1], n), doubleOf(t[2], n), doubleOf(kv.get("r"), n)), n);
					}
					case "rect" -> {
						need(cur != null && t.length >= 5, n, "rect <x> <z> w=<width> d=<depth> [rot=<degrees>] after a feature");
						Map<String, String> kv = shapeValues(t, 3, n, "w", "d", "rot");
						need(kv.containsKey("w") && kv.containsKey("d"), n, "rect needs w= and d=");
						cur.shape(new PlotShape.Rect(doubleOf(t[1], n), doubleOf(t[2], n), doubleOf(kv.get("w"), n), doubleOf(kv.get("d"), n),
								kv.containsKey("rot") ? doubleOf(kv.get("rot"), n) : 0), n);
					}
					case "blob" -> {
						need(cur != null && t.length >= 4, n, "blob <x> <z> [speed=<factor>] [seed=<number>] size=<area> after a feature");
						Map<String, String> kv = shapeValues(t, 3, n, "speed", "seed", "size");
						need(kv.containsKey("size"), n, "blob needs size=");
						cur.shape(new PlotShape.Blob(doubleOf(t[1], n), doubleOf(t[2], n), kv.containsKey("speed") ? doubleOf(kv.get("speed"), n) : 1,
								kv.containsKey("seed") ? longOf(kv.get("seed"), n) : 0, doubleOf(kv.get("size"), n)), n);
					}
					case "path" -> {
						need(cur != null && t.length == 1, n, "path after a feature");
						cur.geometry(Kind.PATH, n);
					}
					case "condition" -> {
						need(cur != null && t.length >= 2, n, "condition <type> [name=value ...] after a feature");
						Id type = Id.parse(t[1]);
						CondBuilder c = new CondBuilder(type, n);
						Optional<io.github.sirgodless.plannedworld.api.condition.Condition> def = reg == null ? Optional.empty() : reg.condition(type);
						for (Map.Entry<String, String> e : keyValues(t, 2, n).entrySet()) {
							c.params.put(e.getKey(), typedValue(def.map(io.github.sirgodless.plannedworld.api.condition.Condition::params).orElse(List.of()),
									e.getKey(), e.getValue(), n));
						}
						if (isCombination(type)) {
							open.push(c);
						} else {
							(open.isEmpty() ? cur.conditions : open.peek().children).add(c.build());
						}
					}
					case "want" -> {
						need(cur != null && open.isEmpty() && t.length >= 2, n,
								"want <type|tag:name> [count=N | min=N max=M] [chance=P] [required] after a feature");
						WantSpec w = parseWant(t, n);
						need(cur.wants.stream().noneMatch(x -> x.target().equals(w.target())), n, "A second want for " + w.target());
						cur.wants.add(w);
					}
					case "end" -> {
						need(t.length == 1 && !open.isEmpty(), n, "end after an open condition block");
						CondBuilder c = open.pop();
						(open.isEmpty() ? cur.conditions : open.peek().children).add(c.build());
					}
					case "v" -> {
						need(cur != null && t.length >= 3 && (cur.kind == Kind.LINE || cur.kind == Kind.AREA || cur.kind == Kind.PATH), n,
								"v <x> <z> [name=value ...] after line, area or path");
						cur.vertices.add(new double[] {doubleOf(t[1], n), doubleOf(t[2], n)});
						Map<String, Double> attrs = new TreeMap<>();
						for (Map.Entry<String, String> e : keyValues(t, 3, n).entrySet()) {
							attrs.put(e.getKey(), doubleOf(e.getValue(), n));
						}
						cur.vertexAttrs.add(attrs);
					}
					default -> throw new DocumentTextException(n, "Unknown command: " + t[0]);
				}
			} catch (IllegalArgumentException e) {
				throw new DocumentTextException(n, e.getMessage());
			}
		}
		if (!open.isEmpty()) {
			throw new DocumentTextException(lines.length, "Condition block " + open.peek().type + " is not closed (missing end)");
		}
		java.util.Map<String, List<Builder>> childrenOf = new java.util.HashMap<>();
		List<Builder> roots = new ArrayList<>();
		for (Builder b : builders) {
			if (b.parent == null) {
				roots.add(b);
			} else {
				childrenOf.computeIfAbsent(b.parent, k -> new ArrayList<>()).add(b);
			}
		}
		List<Feature> features = new ArrayList<>();
		for (Builder b : roots) {
			features.add(assemble(b, childrenOf));
		}
		return new PlanDocument(size, seed, dims, exts, blocked, random, features, List.of());
	}

	private static Feature assemble(Builder b, java.util.Map<String, List<Builder>> childrenOf) {
		List<Feature> children = new ArrayList<>();
		for (Builder c : childrenOf.getOrDefault(b.id, List.of())) {
			children.add(assemble(c, childrenOf));
		}
		return b.build().withChildren(children);
	}

	private static boolean isCombination(Id type) {
		return type.equals(CoreConditions.ALL) || type.equals(CoreConditions.ANY) || type.equals(CoreConditions.NOT);
	}

	private static final class CondBuilder {
		final Id type;
		final int line;
		final TreeMap<String, ParamValue> params = new TreeMap<>();
		final List<ConditionSpec> children = new ArrayList<>();

		CondBuilder(Id type, int line) {
			this.type = type;
			this.line = line;
		}

		ConditionSpec build() {
			return new ConditionSpec(type, params, children);
		}
	}

	private static void need(boolean ok, int line, String usage) {
		if (!ok) {
			throw new DocumentTextException(line, "Expected: " + usage);
		}
	}

	private static Map<String, String> keyValues(String[] t, int from, int line) {
		Map<String, String> kv = new LinkedHashMap<>();
		for (int i = from; i < t.length; i++) {
			int eq = t[i].indexOf('=');
			if (eq <= 0) {
				throw new DocumentTextException(line, "Expected name=value, found: " + t[i]);
			}
			kv.put(t[i].substring(0, eq), t[i].substring(eq + 1));
		}
		return kv;
	}

	/** A {@code want} line: the target, then {@code count=} or {@code min=}/{@code max=}, {@code chance=} and the word {@code required}. */
	private static WantSpec parseWant(String[] t, int line) {
		String target = t[1];
		boolean tag = target.startsWith("tag:");
		need(!target.contains("=") && (tag ? target.length() > 4 : target.contains(":")), line, "A want names a type (namespace:name) or tag:<tag>: " + target);
		boolean required = false;
		Map<String, String> kv = new LinkedHashMap<>();
		for (int i = 2; i < t.length; i++) {
			if (t[i].equals("required")) {
				required = true;
				continue;
			}
			int eq = t[i].indexOf('=');
			need(eq > 0, line, "Expected name=value or required, found: " + t[i]);
			String key = t[i].substring(0, eq);
			need(List.of("count", "min", "max", "chance").contains(key), line, "Unknown argument: " + key);
			need(kv.put(key, t[i].substring(eq + 1)) == null, line, "Twice: " + key);
		}
		need(!kv.containsKey("count") || (!kv.containsKey("min") && !kv.containsKey("max")), line, "count= excludes min= and max=");
		int min;
		int max;
		if (kv.containsKey("count")) {
			min = (int) longOf(kv.get("count"), line);
			max = min;
		} else {
			min = kv.containsKey("min") ? (int) longOf(kv.get("min"), line) : 0;
			max = !kv.containsKey("max") ? min : kv.get("max").equals("unlimited") ? WantSpec.UNLIMITED : (int) longOf(kv.get("max"), line);
		}
		double chance = kv.containsKey("chance") ? doubleOf(kv.get("chance"), line) : 1;
		WantSpec w = new WantSpec(target, min, max, chance, false);
		return required ? w.asRequired() : w;
	}

	/** Name=value pairs of a shape line; only the listed names are allowed. */
	private static Map<String, String> shapeValues(String[] t, int from, int line, String... allowed) {
		Map<String, String> kv = keyValues(t, from, line);
		for (String key : kv.keySet()) {
			if (!List.of(allowed).contains(key)) {
				throw new DocumentTextException(line, "Unknown argument: " + key);
			}
		}
		return kv;
	}

	private static long longOf(String s, int line) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			throw new DocumentTextException(line, "Integer expected: " + s);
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
			throw new DocumentTextException(line, "Number expected: " + s);
		}
	}

	private static final class Builder {
		final String id;
		final Id type;
		final Optional<FeatureType> schema;
		final int line;
		String parent;
		boolean mustHave;
		String generator;
		Kind kind;
		final List<ConditionSpec> conditions = new ArrayList<>();
		final List<WantSpec> wants = new ArrayList<>();
		final TreeMap<String, ParamValue> params = new TreeMap<>();
		final List<double[]> vertices = new ArrayList<>();
		final List<Map<String, Double>> vertexAttrs = new ArrayList<>();
		PlotShape shape;

		Builder(String id, Id type, Optional<FeatureType> schema, int line) {
			this.id = id;
			this.type = type;
			this.schema = schema;
			this.line = line;
		}

		void geometry(Kind k, int line) {
			if (kind != null) {
				throw new DocumentTextException(line, "Geometry already set");
			}
			kind = k;
		}

		void shape(PlotShape s, int line) {
			geometry(Kind.SHAPE, line);
			shape = s;
		}

		ParamValue typed(String name, String value, int line) {
			return typedValue(schema.map(FeatureType::params).orElse(List.of()), name, value, line);
		}

		Feature build() {
			if (kind == null) {
				throw new DocumentTextException(line, "Feature " + id + " has no geometry (at, line, area, path, circle, rect or blob)");
			}
			Geometry g;
			switch (kind) {
				case POINT -> {
					if (vertices.size() != 1) {
						throw new DocumentTextException(line, "Feature " + id + ": at needs exactly one point");
					}
					g = new Geometry.PointGeom(vertices.get(0)[0], vertices.get(0)[1]);
				}
				case LINE -> {
					if (vertices.size() < 2) {
						throw new DocumentTextException(line, "Feature " + id + ": line needs at least two points");
					}
					List<Geometry.Vertex> v = new ArrayList<>();
					for (int i = 0; i < vertices.size(); i++) {
						v.add(new Geometry.Vertex(vertices.get(i)[0], vertices.get(i)[1], vertexAttrs.get(i)));
					}
					g = new Geometry.Polyline(v);
				}
				case SHAPE -> g = Geometry.Polygon.of(shape);
				case PATH -> {
					if (vertices.size() < 3) {
						throw new DocumentTextException(line, "Feature " + id + ": path needs at least three points");
					}
					List<Geometry.PointGeom> r = new ArrayList<>();
					for (double[] p : vertices) {
						r.add(new Geometry.PointGeom(p[0], p[1]));
					}
					g = Geometry.Polygon.of(new PlotShape.Path(r));
				}
				default -> {
					if (vertices.size() < 3) {
						throw new DocumentTextException(line, "Feature " + id + ": area needs at least three points");
					}
					List<Geometry.PointGeom> r = new ArrayList<>();
					for (double[] p : vertices) {
						r.add(new Geometry.PointGeom(p[0], p[1]));
					}
					g = new Geometry.Polygon(r);
				}
			}
			Feature f = Feature.create(id, type, g).withParams(params).withMustHave(mustHave).withConditions(conditions).withWants(wants);
			if (generator != null) {
				f = f.withOrigin(Feature.Origin.generated(generator));
			}
			return f;
		}
	}

	/** Value of a parameter: typed by its schema if there is one, otherwise by its spelling. */
	private static ParamValue typedValue(List<FeatureType.ParamSpec> specs, String name, String value, int line) {
		for (FeatureType.ParamSpec p : specs) {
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
		// without schema: by spelling
		if (value.equals("true") || value.equals("false")) {
			return new ParamValue.Bool(Boolean.parseBoolean(value));
		}
		if (value.startsWith("\"")) {
			return new ParamValue.Text(unquote(value));
		}
		try {
			return new ParamValue.Int(Long.parseLong(value));
		} catch (NumberFormatException ignored) {
			// continue
		}
		try {
			return new ParamValue.Num(Double.parseDouble(value));
		} catch (NumberFormatException ignored) {
			return new ParamValue.Choice(value);
		}
	}

	private static String unquote(String s) {
		return s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
	}

	/** Writes a document in the text format. References cannot be represented. */
	public static String export(PlanDocument doc) {
		StringBuilder sb = new StringBuilder();
		sb.append("world size=").append(doc.worldSize()).append(" seed=").append(doc.seed())
				.append(" min_y=").append(doc.dimensions().minY()).append(" height=").append(doc.dimensions().height())
				.append(" sea_level=").append(doc.dimensions().seaLevel()).append('\n');
		for (PlanDocument.ExtensionRef e : doc.extensions()) {
			sb.append("extension ").append(e.id()).append(' ').append(e.version()).append('\n');
		}
		if (doc.random()) {
			sb.append("random on\n");
		}
		for (String b : doc.blocked()) {
			sb.append("block ").append(b).append('\n');
		}
		for (Feature f : doc.features()) {
			exportFeature(sb, f, null);
		}
		return sb.toString();
	}

	private static void exportFeature(StringBuilder sb, Feature f, String parentId) {
		if (!f.relations().isEmpty()) {
			throw new UnsupportedOperationException("The text format does not support references: " + f.id());
		}
		sb.append("feature ").append(f.id()).append(' ').append(f.type());
		if (parentId != null) {
			sb.append(" in=").append(parentId);
		}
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
			case Geometry.Polygon pg -> exportPolygon(sb, pg);
		}
		for (ConditionSpec c : f.conditions()) {
			exportCondition(sb, c, "  ");
		}
		for (WantSpec w : f.wants()) {
			sb.append("  want ").append(w.target());
			if (w.min() == w.max()) {
				sb.append(" count=").append(w.min());
			} else {
				sb.append(" min=").append(w.min()).append(" max=").append(w.max() == WantSpec.UNLIMITED ? "unlimited" : Integer.toString(w.max()));
			}
			if (w.required()) {
				sb.append(" required");
			} else if (w.chance() != 1) {
				sb.append(" chance=").append(num(w.chance()));
			}
			sb.append('\n');
		}
		for (Feature c : f.children()) {
			exportFeature(sb, c, f.id());
		}
	}

	private static void exportPolygon(StringBuilder sb, Geometry.Polygon pg) {
		switch (pg.shape()) {
			case PlotShape.Circle c -> sb.append("  circle ").append(num(c.x())).append(' ').append(num(c.z())).append(" r=").append(num(c.radius())).append('\n');
			case PlotShape.Rect r -> {
				sb.append("  rect ").append(num(r.x())).append(' ').append(num(r.z())).append(" w=").append(num(r.width())).append(" d=").append(num(r.depth()));
				if (r.rotation() != 0) {
					sb.append(" rot=").append(num(r.rotation()));
				}
				sb.append('\n');
			}
			case PlotShape.Blob b -> sb.append("  blob ").append(num(b.x())).append(' ').append(num(b.z())).append(" speed=").append(num(b.speed()))
					.append(" seed=").append(b.seed()).append(" size=").append(num(b.size())).append('\n');
			case PlotShape.Path p -> {
				sb.append("  path\n");
				for (Geometry.PointGeom q : p.points()) {
					sb.append("  v ").append(num(q.x())).append(' ').append(num(q.z())).append('\n');
				}
			}
			case null -> {
				sb.append("  area\n");
				for (Geometry.PointGeom p : pg.ring()) {
					sb.append("  v ").append(num(p.x())).append(' ').append(num(p.z())).append('\n');
				}
			}
		}
	}

	private static void exportCondition(StringBuilder sb, ConditionSpec c, String indent) {
		sb.append(indent).append("condition ").append(c.type());
		for (Map.Entry<String, ParamValue> p : c.params().entrySet()) {
			sb.append(' ').append(p.getKey()).append('=').append(value(p.getValue()));
		}
		sb.append('\n');
		if (isCombination(c.type())) {
			for (ConditionSpec child : c.children()) {
				exportCondition(sb, child, indent + "  ");
			}
			sb.append(indent).append("end\n");
		}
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
