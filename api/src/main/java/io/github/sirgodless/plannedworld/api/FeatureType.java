package io.github.sirgodless.plannedworld.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/** Registrierung eines Feature-Typs durch eine Erweiterung (Entwurf, Abschnitt 5). */
public record FeatureType(
		Id id,
		GeometryKind geometry,
		double influenceRadius,
		SortedSet<String> tags,
		List<ParamSpec> params,
		SortedSet<String> attachesTo,
		Binding binding,
		int maxPerParent,
		String category,
		int priority) {

	public enum GeometryKind { POINT, POLYLINE, POLYGON }

	/** {@code FREE}: kann allein stehen (Standard). {@code BOUND}: braucht ein Elternteil. */
	public enum Binding { FREE, BOUND }

	public enum ParamKind { NUMBER, INTEGER, BOOLEAN, TEXT, CHOICE, VECTOR, REFERENCE }

	/** Schema eines Parameters. Grenzen {@code min} und {@code max} sind hart. */
	public record ParamSpec(
			String name,
			ParamKind kind,
			Double min,
			Double max,
			Double recommendedMin,
			Double recommendedMax,
			ParamValue defaultValue,
			List<String> choices) {

		public ParamSpec {
			choices = List.copyOf(choices);
		}

		public static ParamSpec number(String name, double min, double max, double defaultValue) {
			return new ParamSpec(name, ParamKind.NUMBER, min, max, null, null, new ParamValue.Num(defaultValue), List.of());
		}

		public static ParamSpec integer(String name, long min, long max, long defaultValue) {
			return new ParamSpec(name, ParamKind.INTEGER, (double) min, (double) max, null, null, new ParamValue.Int(defaultValue), List.of());
		}

		public static ParamSpec choice(String name, List<String> choices, String defaultValue) {
			return new ParamSpec(name, ParamKind.CHOICE, null, null, null, null, new ParamValue.Choice(defaultValue), choices);
		}
	}

	public FeatureType {
		if (influenceRadius < 0 || !Double.isFinite(influenceRadius)) {
			throw new IllegalArgumentException("Einflussradius ungueltig");
		}
		tags = Collections.unmodifiableSortedSet(new TreeSet<>(tags));
		params = List.copyOf(params);
		attachesTo = Collections.unmodifiableSortedSet(new TreeSet<>(attachesTo));
		if (maxPerParent < 0) {
			throw new IllegalArgumentException("maxPerParent darf nicht negativ sein");
		}
	}

	/** Schluessel fuer Texte (Lokalisierung): {@code feature.namespace.name}. */
	public String nameKey() {
		return "feature." + id.namespace() + "." + id.name();
	}

	public static Builder builder(Id id, GeometryKind geometry) {
		return new Builder(id, geometry);
	}

	public static final class Builder {
		private final Id id;
		private final GeometryKind geometry;
		private double influenceRadius;
		private final TreeSet<String> tags = new TreeSet<>();
		private final List<ParamSpec> params = new ArrayList<>();
		private final TreeSet<String> attachesTo = new TreeSet<>();
		private Binding binding = Binding.FREE;
		private int maxPerParent;
		private String category = "misc";
		private int priority;

		private Builder(Id id, GeometryKind geometry) {
			this.id = id;
			this.geometry = geometry;
		}

		public Builder influenceRadius(double r) {
			this.influenceRadius = r;
			return this;
		}

		public Builder tags(String... t) {
			tags.addAll(List.of(t));
			return this;
		}

		public Builder param(ParamSpec p) {
			params.add(p);
			return this;
		}

		public Builder attachesTo(String... a) {
			attachesTo.addAll(List.of(a));
			return this;
		}

		public Builder binding(Binding b) {
			this.binding = b;
			return this;
		}

		public Builder maxPerParent(int m) {
			this.maxPerParent = m;
			return this;
		}

		public Builder category(String c) {
			this.category = c;
			return this;
		}

		public Builder priority(int p) {
			this.priority = p;
			return this;
		}

		public FeatureType build() {
			return new FeatureType(id, geometry, influenceRadius, tags, params, attachesTo, binding, maxPerParent, category, priority);
		}
	}

	/** Alle Typen, die ein Elternteil diesen Typs aufnehmen duerfen, ueber ihre Eintraege in {@code attachesTo}. */
	public boolean accepts(FeatureType child) {
		if (child.attachesTo.contains(id.toString())) {
			return true;
		}
		for (String t : tags) {
			if (child.attachesTo.contains("tag:" + t)) {
				return true;
			}
		}
		return false;
	}

	public static Collection<String> emptyTags() {
		return List.of();
	}
}
