package io.github.sirgodless.plannedworld.api.condition;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import java.util.List;
import java.util.Set;

/**
 * Registrable building block of the conditions of a feature (design doc, section 6). It only reads, without side
 * effects, and names what it reads. If the meaning changes, the condition gets a new ID.
 */
public interface Condition {

	Id id();

	/** Parameter schema with hard bounds and defaults (like feature types). */
	default List<FeatureType.ParamSpec> params() {
		return List.of();
	}

	/** Fields that the condition reads. The core orders the resolution after the stages that write them. */
	default Set<Id> readsFields() {
		return Set.of();
	}

	ConditionResult evaluate(ConditionContext context, ConditionSpec spec);

	/** Number from the spec, otherwise the default of the schema. */
	default double number(ConditionSpec spec, String name) {
		ParamValue v = value(spec, name);
		return switch (v) {
			case ParamValue.Num n -> n.value();
			case ParamValue.Int i -> (double) i.value();
			default -> throw new IllegalArgumentException("Parameter is not a number: " + name);
		};
	}

	/** Text or choice from the spec, otherwise the default of the schema. */
	default String text(ConditionSpec spec, String name) {
		ParamValue v = value(spec, name);
		return switch (v) {
			case ParamValue.Text t -> t.value();
			case ParamValue.Choice c -> c.value();
			default -> throw new IllegalArgumentException("Parameter is not a text: " + name);
		};
	}

	private ParamValue value(ConditionSpec spec, String name) {
		ParamValue v = spec.params().get(name);
		if (v == null) {
			for (FeatureType.ParamSpec p : params()) {
				if (p.name().equals(name)) {
					v = p.defaultValue();
				}
			}
		}
		if (v == null) {
			throw new IllegalArgumentException("Parameter missing: " + name);
		}
		return v;
	}
}
