package io.github.sirgodless.plannedworld.core.document;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.core.condition.ConditionChecks;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks a document against the registrations (design doc, sections 4, 5 and 9). The messages come in
 * a fixed order (tree by ID). Errors mean: cannot be built.
 */
public final class DocumentValidator {

	private DocumentValidator() {
	}

	public static List<Message> validate(PlanDocument doc, ExtensionRegistry reg) {
		List<Message> out = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		collectIds(doc.features(), ids, new HashSet<>(), out);
		for (Feature f : doc.features()) {
			check(f, null, 0, doc, reg, ids, out);
		}
		// extensions with a different version than loaded: warning, not error
		Map<String, String> loaded = new HashMap<>();
		for (PlanDocument.ExtensionRef r : reg.extensions()) {
			loaded.put(r.id().toString(), r.version());
		}
		for (PlanDocument.ExtensionRef need : doc.extensions()) {
			String have = loaded.get(need.id().toString());
			if (have != null && !have.equals(need.version())) {
				out.add(Message.warning(null, need.id().toString(),
						LocalizedText.of("validation.extension_version", need.id().toString(), need.version(), have)));
			}
		}
		return out;
	}

	public static boolean hasErrors(List<Message> messages) {
		return messages.stream().anyMatch(m -> m.severity() == Message.Severity.ERROR);
	}

	private static void collectIds(List<Feature> list, Set<String> ids, Set<String> dups, List<Message> out) {
		for (Feature f : list) {
			if (!ids.add(f.id()) && dups.add(f.id())) {
				out.add(Message.error(f.id(), "core", LocalizedText.of("validation.duplicate_id", f.id())));
			}
			collectIds(f.children(), ids, dups, out);
		}
	}

	private static void check(Feature f, FeatureType parent, int depth, PlanDocument doc, ExtensionRegistry reg,
			Set<String> ids, List<Message> out) {
		if (depth > DocumentCodec.MAX_DEPTH) {
			out.add(Message.error(f.id(), "core", LocalizedText.of("validation.too_deep", f.id(), String.valueOf(DocumentCodec.MAX_DEPTH))));
			return;
		}
		FeatureType type = reg.type(f.type()).orElse(null);
		if (type == null) {
			out.add(Message.error(f.id(), "core", LocalizedText.of("validation.unknown_type", f.id(), f.type().toString())));
			return;
		}
		String src = reg.sourceOfType(type.id());
		if (isBlocked(doc, type)) {
			out.add(Message.warning(f.id(), src, LocalizedText.of("validation.blocked_type", f.id(), type.id().toString())));
		}
		if (!geometryMatches(type.geometry(), f.geometry())) {
			out.add(Message.error(f.id(), src, LocalizedText.of("validation.geometry_kind", f.id(), type.geometry().name())));
		}
		if (f.geometry() instanceof Geometry.Polygon ring && GeometryMath.selfIntersects(ring)) {
			out.add(Message.warning(f.id(), src, LocalizedText.of("validation.polygon_self_intersects", f.id())));
		}
		checkParams(f, type, src, out);
		for (ConditionSpec c : f.conditions()) {
			for (LocalizedText problem : ConditionChecks.check(c, reg, f.id())) {
				out.add(Message.error(f.id(), src, problem));
			}
		}
		for (WantSpec w : f.wants()) {
			if (!w.target().startsWith("tag:") && reg.type(Id.parse(w.target())).isEmpty()) {
				out.add(Message.error(f.id(), src, LocalizedText.of("validation.unknown_want_target", f.id(), w.target())));
			}
		}
		if (parent == null) {
			if (type.binding() == FeatureType.Binding.BOUND) {
				out.add(Message.error(f.id(), src, LocalizedText.of("validation.bound_without_parent", f.id(), type.id().toString())));
			}
		} else if (!parent.accepts(type)) {
			out.add(Message.error(f.id(), src, LocalizedText.of("validation.not_attachable", f.id(), type.id().toString(), parent.id().toString())));
		}
		for (Feature.Relation rel : f.relations()) {
			if (!ids.contains(rel.targetId())) {
				out.add(Message.warning(f.id(), src, LocalizedText.of("validation.relation_target_missing", f.id(), rel.role(), rel.targetId())));
			}
		}
		Map<String, Integer> perType = new HashMap<>();
		for (Feature c : f.children()) {
			String key = c.type().toString();
			int n = perType.merge(key, 1, Integer::sum);
			FeatureType ct = reg.type(c.type()).orElse(null);
			if (ct != null && ct.maxPerParent() > 0 && n == ct.maxPerParent() + 1) {
				out.add(Message.error(c.id(), reg.sourceOfType(ct.id()),
						LocalizedText.of("validation.too_many_parts", c.id(), key, String.valueOf(ct.maxPerParent()), f.id())));
			}
		}
		for (Feature c : f.children()) {
			check(c, type, depth + 1, doc, reg, ids, out);
		}
	}

	private static void checkParams(Feature f, FeatureType type, String src, List<Message> out) {
		Map<String, FeatureType.ParamSpec> specs = new HashMap<>();
		for (FeatureType.ParamSpec s : type.params()) {
			specs.put(s.name(), s);
		}
		for (Map.Entry<String, ParamValue> e : f.params().entrySet()) {
			FeatureType.ParamSpec spec = specs.get(e.getKey());
			if (spec == null) {
				out.add(Message.warning(f.id(), src, LocalizedText.of("validation.unknown_param", f.id(), e.getKey())));
				continue;
			}
			if (!Validation.kindMatches(spec.kind(), e.getValue())) {
				out.add(Message.error(f.id(), src, LocalizedText.of("validation.param_kind", f.id(), e.getKey(), spec.kind().name())));
				continue;
			}
			Double v = Validation.numeric(e.getValue());
			if (v != null && ((spec.min() != null && v < spec.min()) || (spec.max() != null && v > spec.max()))) {
				out.add(Message.error(f.id(), src, LocalizedText.of("validation.param_out_of_range", f.id(), e.getKey(),
						String.valueOf(v), String.valueOf(spec.min()), String.valueOf(spec.max()))));
			}
			if (spec.kind() == FeatureType.ParamKind.CHOICE && e.getValue() instanceof ParamValue.Choice c
					&& !spec.choices().contains(c.value())) {
				out.add(Message.error(f.id(), src, LocalizedText.of("validation.param_choice", f.id(), e.getKey(), c.value())));
			}
		}
	}

	private static boolean isBlocked(PlanDocument doc, FeatureType type) {
		return doc.blocked().contains(type.id().toString()) || doc.blocked().contains(type.id().namespace() + ":*");
	}

	private static boolean geometryMatches(FeatureType.GeometryKind kind, Geometry g) {
		return switch (kind) {
			case POINT -> g instanceof Geometry.PointGeom;
			case POLYLINE -> g instanceof Geometry.Polyline;
			case POLYGON -> g instanceof Geometry.Polygon;
		};
	}
}
