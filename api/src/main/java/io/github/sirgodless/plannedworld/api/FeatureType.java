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
		int priority,
		TerrainShaper shaper,
		List<ClaimSpec> claims,
		java.util.SortedMap<String, ClaimResponse> responses,
		String influenceParam,
		double influenceFactor) {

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
		claims = List.copyOf(claims);
		responses = Collections.unmodifiableSortedMap(new java.util.TreeMap<>(responses));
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
		private TerrainShaper shaper;
		private final List<ClaimSpec> claims = new ArrayList<>();
		private final java.util.TreeMap<String, ClaimResponse> responses = new java.util.TreeMap<>();
		private String influenceParam;
		private double influenceFactor;

		private Builder(Id id, GeometryKind geometry) {
			this.id = id;
			this.geometry = geometry;
		}

		public Builder influenceRadius(double r) {
			this.influenceRadius = r;
			return this;
		}

		/** Der Einflussradius waechst um {@code factor * Parameter(name)} (zum Beispiel der Radius eines Huegels). */
		public Builder influenceFromParam(String name, double factor) {
			this.influenceParam = name;
			this.influenceFactor = factor;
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

		/** Formt das Gelaende fuer Features dieses Typs. */
		public Builder shaper(TerrainShaper s) {
			this.shaper = s;
			return this;
		}

		/** Raumanspruch dieses Typs (Entwurf, Abschnitt 22). */
		public Builder claim(ClaimSpec c) {
			claims.add(c);
			return this;
		}

		/** Wie dieser Typ reagiert, wenn ein Anspruch ihn betrifft, der {@code repelsTag} nennt. */
		public Builder onClaim(String repelsTag, ClaimResponse r) {
			responses.put(repelsTag, r);
			return this;
		}

		public FeatureType build() {
			return new FeatureType(id, geometry, influenceRadius, tags, params, attachesTo, binding, maxPerParent, category, priority,
					shaper, claims, responses, influenceParam, influenceFactor);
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

	/** Einflussradius dieses Features: fester Teil plus Anteil eines Parameters. */
	public double influence(Feature f) {
		return influenceParam == null ? influenceRadius : influenceRadius + influenceFactor * numberParam(f, influenceParam);
	}

	/** Antwort auf einen Anspruch mit diesem Tag, Standard {@code WARN}. */
	public ClaimResponse responseTo(String repelsTag) {
		return responses.getOrDefault(repelsTag, ClaimResponse.WARN);
	}

	/** Wert eines Zahlenparameters aus dem Feature, sonst der Standardwert aus dem Schema. */
	public double numberParam(Feature f, String name) {
		ParamValue v = f.params().get(name);
		if (v == null) {
			for (ParamSpec p : params) {
				if (p.name().equals(name)) {
					v = p.defaultValue();
				}
			}
		}
		return switch (v) {
			case ParamValue.Num n -> n.value();
			case ParamValue.Int i -> (double) i.value();
			case null -> throw new IllegalArgumentException("Parameter fehlt: " + name);
			default -> throw new IllegalArgumentException("Parameter ist keine Zahl: " + name);
		};
	}

	/** Wert eines Auswahlparameters aus dem Feature, sonst der Standardwert aus dem Schema. */
	public String choiceParam(Feature f, String name) {
		ParamValue v = f.params().get(name);
		if (v == null) {
			for (ParamSpec p : params) {
				if (p.name().equals(name)) {
					v = p.defaultValue();
				}
			}
		}
		if (v instanceof ParamValue.Choice c) {
			return c.value();
		}
		throw new IllegalArgumentException("Parameter ist keine Auswahl: " + name);
	}

	public static Collection<String> emptyTags() {
		return List.of();
	}
}
