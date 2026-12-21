package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;
import java.util.List;

/**
 * Dependency of a feature type (design doc, sections 7 and 40.1): in the same settlement (the closest parent that is not a plot)
 * there has to be a feature that matches one of the alternatives, otherwise the feature is not built. An alternative is a type
 * ID or {@code tag:<tag>}, so a smith can need "a market, a mine or a travelling trader" with the tag {@code trade}.
 */
public record NeedSpec(List<String> anyOf) {

	public NeedSpec {
		if (anyOf == null || anyOf.isEmpty() || anyOf.stream().anyMatch(a -> a == null || a.isBlank())) {
			throw new IllegalArgumentException("A need names at least one alternative");
		}
		anyOf = List.copyOf(anyOf);
	}

	/** A single type. */
	public static NeedSpec require(Id type) {
		return new NeedSpec(List.of(type.toString()));
	}

	/** Any one of the alternatives: type IDs or {@code tag:<tag>}. */
	public static NeedSpec anyOf(String... alternatives) {
		return new NeedSpec(List.of(alternatives));
	}

	/** Whether a type is one of the alternatives. */
	public boolean matches(FeatureType type) {
		for (String a : anyOf) {
			if (a.startsWith("tag:") ? type.tags().contains(a.substring(4)) : type.id().toString().equals(a)) {
				return true;
			}
		}
		return false;
	}

	/** The alternatives as one text, for messages. */
	public String describe() {
		return String.join("|", anyOf);
	}
}
