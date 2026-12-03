package io.github.sirgodless.plannedworld.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Ein Feature im Plan-Dokument (Entwurf, Abschnitt 4). Kinder und Verweise liegen in kanonischer
 * Reihenfolge (nach ID), damit gleiche Inhalte gleiche Bytes ergeben.
 */
public record Feature(
		String id,
		Id type,
		Geometry geometry,
		Vertical vertical,
		SortedMap<String, ParamValue> params,
		SortedMap<String, ParamValue> attributes,
		SortedSet<String> tags,
		Origin origin,
		boolean mustHave,
		List<Feature> children,
		List<Relation> relations,
		List<RawField> unknown) {

	public enum VerticalMode { SURFACE, ABSOLUTE, RELATIVE_SURFACE, RELATIVE_BEDROCK }

	/** Vorbereitung fuer Untergrund-Features. Standard ist die Oberflaeche. */
	public record Vertical(VerticalMode mode, double min, double max) {
		public static final Vertical SURFACE = new Vertical(VerticalMode.SURFACE, 0, 0);
	}

	public enum OriginKind { MANUAL, GENERATED }

	public record Origin(OriginKind kind, String generator) {
		public static final Origin MANUAL = new Origin(OriginKind.MANUAL, "");

		public static Origin generated(String generator) {
			return new Origin(OriginKind.GENERATED, generator);
		}
	}

	/** Verweis ohne Besitzbeziehung, zum Beispiel Rolle {@code from} auf Feature X. */
	public record Relation(String role, String targetId) {
	}

	public Feature {
		if (id == null || id.isEmpty()) {
			throw new IllegalArgumentException("Feature ohne ID");
		}
		params = immutable(params);
		attributes = immutable(attributes);
		tags = Collections.unmodifiableSortedSet(new TreeSet<>(tags));
		List<Feature> sortedChildren = new ArrayList<>(children);
		sortedChildren.sort(Comparator.comparing(Feature::id));
		children = List.copyOf(sortedChildren);
		List<Relation> sortedRelations = new ArrayList<>(relations);
		sortedRelations.sort(Comparator.comparing(Relation::role).thenComparing(Relation::targetId));
		relations = List.copyOf(sortedRelations);
		unknown = List.copyOf(unknown);
	}

	public static Feature create(String id, Id type, Geometry geometry) {
		return new Feature(id, type, geometry, Vertical.SURFACE, new TreeMap<>(), new TreeMap<>(), new TreeSet<>(), Origin.MANUAL,
				false, List.of(), List.of(), List.of());
	}

	public Feature withParams(Map<String, ParamValue> p) {
		return new Feature(id, type, geometry, vertical, immutable(p), attributes, tags, origin, mustHave, children, relations, unknown);
	}

	public Feature withParam(String name, ParamValue value) {
		TreeMap<String, ParamValue> copy = new TreeMap<>(params);
		copy.put(name, value);
		return withParams(copy);
	}

	public Feature withAttributes(Map<String, ParamValue> a) {
		return new Feature(id, type, geometry, vertical, params, immutable(a), tags, origin, mustHave, children, relations, unknown);
	}

	public Feature withTags(java.util.Collection<String> t) {
		return new Feature(id, type, geometry, vertical, params, attributes, new TreeSet<>(t), origin, mustHave, children, relations, unknown);
	}

	public Feature withGeometry(Geometry g) {
		return new Feature(id, type, g, vertical, params, attributes, tags, origin, mustHave, children, relations, unknown);
	}

	public Feature withOrigin(Origin o) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, o, mustHave, children, relations, unknown);
	}

	public Feature withMustHave(boolean m) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, m, children, relations, unknown);
	}

	public Feature withChildren(List<Feature> c) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, c, relations, unknown);
	}

	public Feature withRelations(List<Relation> r) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, children, r, unknown);
	}

	public Feature withUnknown(List<RawField> u) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, children, relations, u);
	}

	private static SortedMap<String, ParamValue> immutable(Map<String, ParamValue> m) {
		return Collections.unmodifiableSortedMap(new TreeMap<>(m));
	}
}
