package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;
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
 * A feature in the plan document (design doc, section 4). Children and references are kept in canonical
 * order (by ID) so that equal content gives equal bytes.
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
		List<ConditionSpec> conditions,
		List<WantSpec> wants,
		List<Feature> children,
		List<Relation> relations,
		List<RawField> unknown) {

	public enum VerticalMode { SURFACE, ABSOLUTE, RELATIVE_SURFACE, RELATIVE_BEDROCK }

	/** Preparation for underground features. The default is the surface. */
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

	/** Reference without ownership, for example role {@code from} pointing at feature X. */
	public record Relation(String role, String targetId) {
	}

	public Feature {
		if (id == null || id.isEmpty()) {
			throw new IllegalArgumentException("Feature without ID");
		}
		params = immutable(params);
		attributes = immutable(attributes);
		tags = Collections.unmodifiableSortedSet(new TreeSet<>(tags));
		List<Feature> sortedChildren = new ArrayList<>(children);
		sortedChildren.sort(Comparator.comparing(Feature::id));
		children = List.copyOf(sortedChildren);
		conditions = List.copyOf(conditions);
		wants = List.copyOf(wants);
		List<Relation> sortedRelations = new ArrayList<>(relations);
		sortedRelations.sort(Comparator.comparing(Relation::role).thenComparing(Relation::targetId));
		relations = List.copyOf(sortedRelations);
		unknown = List.copyOf(unknown);
	}

	public static Feature create(String id, Id type, Geometry geometry) {
		return new Feature(id, type, geometry, Vertical.SURFACE, new TreeMap<>(), new TreeMap<>(), new TreeSet<>(), Origin.MANUAL,
				false, List.of(), List.of(), List.of(), List.of(), List.of());
	}

	public Feature withParams(Map<String, ParamValue> p) {
		return new Feature(id, type, geometry, vertical, immutable(p), attributes, tags, origin, mustHave, conditions, wants, children, relations, unknown);
	}

	public Feature withParam(String name, ParamValue value) {
		TreeMap<String, ParamValue> copy = new TreeMap<>(params);
		copy.put(name, value);
		return withParams(copy);
	}

	public Feature withAttributes(Map<String, ParamValue> a) {
		return new Feature(id, type, geometry, vertical, params, immutable(a), tags, origin, mustHave, conditions, wants, children, relations, unknown);
	}

	public Feature withTags(java.util.Collection<String> t) {
		return new Feature(id, type, geometry, vertical, params, attributes, new TreeSet<>(t), origin, mustHave, conditions, wants, children, relations, unknown);
	}

	public Feature withGeometry(Geometry g) {
		return new Feature(id, type, g, vertical, params, attributes, tags, origin, mustHave, conditions, wants, children, relations, unknown);
	}

	public Feature withOrigin(Origin o) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, o, mustHave, conditions, wants, children, relations, unknown);
	}

	public Feature withMustHave(boolean m) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, m, conditions, wants, children, relations, unknown);
	}

	/** Conditions of this feature. If empty, the defaults of the type apply. */
	public Feature withConditions(List<ConditionSpec> c) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, c, wants, children, relations, unknown);
	}

	/** Wishes of this feature. They replace the wishes of its type with the same target. */
	public Feature withWants(List<WantSpec> w) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, conditions, w, children, relations, unknown);
	}

	public Feature withChildren(List<Feature> c) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, conditions, wants, c, relations, unknown);
	}

	public Feature withRelations(List<Relation> r) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, conditions, wants, children, r, unknown);
	}

	public Feature withUnknown(List<RawField> u) {
		return new Feature(id, type, geometry, vertical, params, attributes, tags, origin, mustHave, conditions, wants, children, relations, u);
	}

	private static SortedMap<String, ParamValue> immutable(Map<String, ParamValue> m) {
		return Collections.unmodifiableSortedMap(new TreeMap<>(m));
	}
}
