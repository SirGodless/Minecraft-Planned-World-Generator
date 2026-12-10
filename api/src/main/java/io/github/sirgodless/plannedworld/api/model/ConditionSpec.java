package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Use of a registered condition in the data of a feature (design doc, section 6): type, parameters and, for the
 * built-in combinations {@code all}, {@code any} and {@code not}, the nested conditions.
 */
public record ConditionSpec(Id type, SortedMap<String, ParamValue> params, List<ConditionSpec> children) {

	public ConditionSpec {
		params = Collections.unmodifiableSortedMap(new TreeMap<>(params));
		children = List.copyOf(children);
	}

	public static ConditionSpec of(Id type, Map<String, ParamValue> params) {
		return new ConditionSpec(type, new TreeMap<>(params), List.of());
	}

	public static ConditionSpec of(Id type) {
		return of(type, Map.of());
	}

	public static ConditionSpec combine(Id type, List<ConditionSpec> children) {
		return new ConditionSpec(type, new TreeMap<>(), children);
	}

	public ConditionSpec with(String name, ParamValue value) {
		TreeMap<String, ParamValue> copy = new TreeMap<>(params);
		copy.put(name, value);
		return new ConditionSpec(type, copy, children);
	}

	public ConditionSpec num(String name, double value) {
		return with(name, new ParamValue.Num(value));
	}
}
