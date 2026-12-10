package io.github.sirgodless.plannedworld.core.condition;

import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.Validation;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the use of conditions against their registration: known type, parameters inside the hard bounds,
 * sensible nesting (design doc, sections 5 and 6). The first argument of every text is {@code owner}: the feature ID or
 * the type that carries the condition.
 */
public final class ConditionChecks {

	private ConditionChecks() {
	}

	public static List<LocalizedText> check(ConditionSpec spec, ExtensionRegistry reg) {
		return check(spec, reg, "?");
	}

	public static List<LocalizedText> check(ConditionSpec spec, ExtensionRegistry reg, String owner) {
		List<LocalizedText> out = new ArrayList<>();
		walk(spec, reg, owner, 0, out);
		return out;
	}

	private static void walk(ConditionSpec spec, ExtensionRegistry reg, String owner, int depth, List<LocalizedText> out) {
		if (depth > DocumentCodec.MAX_DEPTH) {
			out.add(LocalizedText.of("validation.condition_too_deep", owner, String.valueOf(DocumentCodec.MAX_DEPTH)));
			return;
		}
		Condition c = reg.condition(spec.type()).orElse(null);
		if (c == null) {
			out.add(LocalizedText.of("validation.unknown_condition", owner, spec.type().toString()));
			return;
		}
		Map<String, FeatureType.ParamSpec> specs = new HashMap<>();
		for (FeatureType.ParamSpec p : c.params()) {
			specs.put(p.name(), p);
		}
		for (Map.Entry<String, ParamValue> e : spec.params().entrySet()) {
			FeatureType.ParamSpec p = specs.get(e.getKey());
			String where = spec.type() + "." + e.getKey();
			if (p == null) {
				out.add(LocalizedText.of("validation.condition_unknown_param", owner, where));
				continue;
			}
			if (!Validation.kindMatches(p.kind(), e.getValue())) {
				out.add(LocalizedText.of("validation.condition_param_kind", owner, where, p.kind().name()));
				continue;
			}
			Double v = Validation.numeric(e.getValue());
			if (v != null && ((p.min() != null && v < p.min()) || (p.max() != null && v > p.max()))) {
				out.add(LocalizedText.of("validation.condition_param_out_of_range", owner, where, String.valueOf(v), String.valueOf(p.min()),
						String.valueOf(p.max())));
			}
			if (p.kind() == FeatureType.ParamKind.CHOICE && e.getValue() instanceof ParamValue.Choice ch && !p.choices().contains(ch.value())) {
				out.add(LocalizedText.of("validation.condition_param_choice", owner, where, ch.value()));
			}
		}
		boolean combination = spec.type().equals(CoreConditions.ALL) || spec.type().equals(CoreConditions.ANY) || spec.type().equals(CoreConditions.NOT);
		if (!combination && !spec.children().isEmpty()) {
			out.add(LocalizedText.of("validation.condition_children", owner, spec.type().toString()));
		}
		if (spec.type().equals(CoreConditions.NOT) && spec.children().size() != 1) {
			out.add(LocalizedText.of("validation.condition_not_arity", owner, String.valueOf(spec.children().size())));
		}
		for (ConditionSpec child : spec.children()) {
			walk(child, reg, owner, depth + 1, out);
		}
	}
}
