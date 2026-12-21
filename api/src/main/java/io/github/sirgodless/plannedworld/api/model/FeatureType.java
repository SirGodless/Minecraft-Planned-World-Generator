package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.ClaimResponse;
import io.github.sirgodless.plannedworld.api.stage.TerrainShaper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/** Registration of a feature type by an extension (design doc, section 5). */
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
		int tier,
		TerrainShaper shaper,
		List<ClaimSpec> claims,
		java.util.SortedMap<String, ClaimResponse> responses,
		String influenceParam,
		double influenceFactor,
		List<ConditionSpec> conditions,
		List<NeedSpec> needs,
		Leveling leveling,
		PlotRules plotRules,
		SortedSet<String> fitsPlot,
		boolean consumesPlot,
		List<WantSpec> wants) {

	public enum GeometryKind { POINT, POLYLINE, POLYGON }

	/** {@code FREE}: can stand alone (default). {@code BOUND}: needs a parent. */
	public enum Binding { FREE, BOUND }

	public enum ParamKind { NUMBER, INTEGER, BOOLEAN, TEXT, CHOICE, VECTOR, REFERENCE }

	/** Schema of a parameter. The bounds {@code min} and {@code max} are hard. */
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
			throw new IllegalArgumentException("Invalid influence radius");
		}
		tags = Collections.unmodifiableSortedSet(new TreeSet<>(tags));
		params = List.copyOf(params);
		attachesTo = Collections.unmodifiableSortedSet(new TreeSet<>(attachesTo));
		claims = List.copyOf(claims);
		responses = Collections.unmodifiableSortedMap(new java.util.TreeMap<>(responses));
		conditions = List.copyOf(conditions);
		needs = List.copyOf(needs);
		fitsPlot = Collections.unmodifiableSortedSet(new TreeSet<>(fitsPlot));
		wants = List.copyOf(wants);
		if (plotRules != null && geometry != GeometryKind.POLYGON) {
			throw new IllegalArgumentException("A plot type has polygon geometry");
		}
		if (tier < 0 || tier > Tiers.MAX) {
			throw new IllegalArgumentException("tier must be between 0 and " + Tiers.MAX);
		}
		if (maxPerParent < 0) {
			throw new IllegalArgumentException("maxPerParent must not be negative");
		}
	}

	/** Conditions that apply to a feature: its own, otherwise the defaults of the type. */
	public List<ConditionSpec> conditionsOf(Feature f) {
		return f.conditions().isEmpty() ? conditions : f.conditions();
	}

	/** The wishes that count for a feature of this type: the defaults of the type, changed by the wishes of the feature. */
	public List<WantSpec> wantsOf(Feature f) {
		return WantSpec.effective(wants, f.wants());
	}

	public boolean isPlotType() {
		return plotRules != null;
	}

	/** Key for texts (localization): {@code feature.namespace.name}. */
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
		private int tier;
		private TerrainShaper shaper;
		private final List<ClaimSpec> claims = new ArrayList<>();
		private final java.util.TreeMap<String, ClaimResponse> responses = new java.util.TreeMap<>();
		private String influenceParam;
		private double influenceFactor;
		private final List<ConditionSpec> conditions = new ArrayList<>();
		private final List<NeedSpec> needs = new ArrayList<>();
		private Leveling leveling;
		private PlotRules plotRules;
		private final List<WantSpec> wants = new ArrayList<>();
		private final TreeSet<String> fitsPlot = new TreeSet<>();
		private boolean consumesPlot;

		private Builder(Id id, GeometryKind geometry) {
			this.id = id;
			this.geometry = geometry;
		}

		public Builder influenceRadius(double r) {
			this.influenceRadius = r;
			return this;
		}

		/** The influence radius grows by {@code factor * parameter(name)} (for example the radius of a hill). */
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

		/**
		 * Level of the type in the hierarchy of the world, see {@link Tiers}. 0 (the default) means none: such a type is
		 * not ordered by tier. The tier gives the rough order of generation; dependencies only point to the same or a coarser
		 * level (a number that is not greater).
		 */
		public Builder tier(int t) {
			this.tier = t;
			return this;
		}

		/** Shapes the terrain for features of this type. */
		public Builder shaper(TerrainShaper s) {
			this.shaper = s;
			return this;
		}

		/** Space claim of this type (design doc, section 22). */
		public Builder claim(ClaimSpec c) {
			claims.add(c);
			return this;
		}

		/** How this type reacts when a claim naming {@code repelsTag} affects it. */
		public Builder onClaim(String repelsTag, ClaimResponse r) {
			responses.put(repelsTag, r);
			return this;
		}

		/** Condition that applies to features of this type if they name no conditions of their own (design doc, section 6). */
		public Builder condition(ConditionSpec c) {
			conditions.add(c);
			return this;
		}

		/** Dependency on a sibling feature (design doc, section 7). */
		public Builder need(NeedSpec n) {
			needs.add(n);
			return this;
		}

		/** A default wish of every feature of this type for its contents (design doc, section 40.1). */
		public Builder want(WantSpec w) {
			wants.add(w);
			return this;
		}

		/** How this type levels the plot it stands in (design doc, section 8). */
		public Builder leveling(Leveling l) {
			this.leveling = l;
			return this;
		}

		/**
		 * Makes this a plot type (design doc, section 39): the parents are the {@code attachesTo} entries, the queries are the
		 * conditions of the type.
		 */
		public Builder plotRules(PlotRules r) {
			this.plotRules = r;
			return this;
		}

		/**
		 * Plot types that features of this type fit into (a feature of this type may stand in a plot of one of them). The type
		 * becomes bound to them: they are added to {@code attachesTo}.
		 */
		public Builder fitsPlot(Id... plotTypes) {
			for (Id id : plotTypes) {
				fitsPlot.add(id.toString());
				attachesTo.add(id.toString());
			}
			this.binding = Binding.BOUND;
			return this;
		}

		/** Whether a feature of this type uses up the plot it stands in (no other feature may take it). */
		public Builder consumesPlot(boolean c) {
			this.consumesPlot = c;
			return this;
		}

		public FeatureType build() {
			return new FeatureType(id, geometry, influenceRadius, tags, params, attachesTo, binding, maxPerParent, category, priority, tier,
					shaper, claims, responses, influenceParam, influenceFactor, conditions, needs, leveling, plotRules, fitsPlot, consumesPlot, List.copyOf(wants));
		}
	}

	/** All types that may accept a parent of this type, via their entries in {@code attachesTo}. */
	public boolean accepts(FeatureType child) {
		if (child.attachesTo.contains(id.toString())) {
			return true;
		}
		for (String a : child.attachesTo) {
			if (a.startsWith("tag:") && hasTag(a.substring(4))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether this type has the tag, or a tag below it: tags are hierarchical, the levels are separated by a colon. The tag
	 * {@code farm} is carried by {@code farm}, {@code farm:grain} and {@code farm:grain:wheat}, the tag {@code farm:grain} only by
	 * {@code farm:grain} and what is below it.
	 */
	public boolean hasTag(String wanted) {
		for (String t : tags) {
			if (t.equals(wanted) || t.startsWith(wanted + ":")) {
				return true;
			}
		}
		return false;
	}

	/** Influence radius of this feature: fixed part plus a share of a parameter. */
	public double influence(Feature f) {
		return influenceParam == null ? influenceRadius : influenceRadius + influenceFactor * numberParam(f, influenceParam);
	}

	/** Response to a claim with this tag, default {@code WARN}. */
	public ClaimResponse responseTo(String repelsTag) {
		return responses.getOrDefault(repelsTag, ClaimResponse.WARN);
	}

	/** Value of a number parameter from the feature, otherwise the default from the schema. */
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
			case null -> throw new IllegalArgumentException("Parameter missing: " + name);
			default -> throw new IllegalArgumentException("Parameter is not a number: " + name);
		};
	}

	/** Value of a choice parameter from the feature, otherwise the default from the schema. */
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
		throw new IllegalArgumentException("Parameter is not a choice: " + name);
	}
}
