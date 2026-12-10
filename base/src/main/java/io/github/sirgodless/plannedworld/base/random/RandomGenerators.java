package io.github.sirgodless.plannedworld.base.random;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.base.BaseConditions;
import io.github.sirgodless.plannedworld.base.BaseFeatures;
import io.github.sirgodless.plannedworld.base.continent.ContinentGenerator;
import io.github.sirgodless.plannedworld.base.landform.LandformGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The generators of the random mode in the base extension (milestone 5): hills and lakes (details, phase 2, they need the land of
 * the continents of phase 0) and villages (settlements, phase 3, they look for the lakes of phase 2). The phases follow from the
 * tiers of the types ({@link Tiers#phaseOf}); phase 1 is kept free for the landforms.
 *
 * <p>All three scatter points the same way ({@link Scatter}): the number of features follows from a density per square
 * kilometre, the positions are drawn uniformly, and a position is kept if it keeps its distance to other features and
 * if the conditions of the feature let it pass. The weight of the conditions is the probability to keep it
 * (rejection sampling), so a weight below 1 makes a place less likely, not impossible.
 */
public final class RandomGenerators {

	static final Id HILLS = new Id("plannedworld", "hills");
	static final Id LAKES = new Id("plannedworld", "lakes");
	static final Id VILLAGES = new Id("plannedworld", "villages");

	/** Attempts per wanted feature before the generator gives up. */
	private static final int ATTEMPTS = 60;

	private RandomGenerators() {
	}

	public static List<FeatureGenerator> all() {
		return List.of(new ContinentGenerator(), new LandformGenerator(), new Hills(), new Lakes(), new Villages());
	}

	private static double round(double v) {
		return Math.round(v * 10) / 10.0;
	}

	private static ParamValue num(double v) {
		return new ParamValue.Num(v);
	}

	private static ConditionSpec condition(Id type, String k1, double v1, String k2, double v2) {
		return ConditionSpec.of(type, Map.of(k1, num(v1), k2, num(v2)));
	}

	/** Radius of the part of the feature that others must keep away from. Zero for types without one. */
	static double radiusOf(Feature f) {
		for (String name : List.of("radius", "width")) {
			if (f.params().get(name) instanceof ParamValue.Num n) {
				return name.equals("width") ? n.value() / 2 : n.value();
			}
		}
		return 0;
	}

	/** Scatters features of one type. Subclasses sample the parameters and conditions of a candidate. */
	abstract static class Scatter implements FeatureGenerator {
		private final Id id;
		private final int phase;
		private final Id type;
		private final String idPrefix;
		private final double densityPerKm2;
		private final Set<String> avoidTags;

		Scatter(Id id, int phase, Id type, String idPrefix, double densityPerKm2, Set<String> avoidTags) {
			this.id = id;
			this.phase = phase;
			this.type = type;
			this.idPrefix = idPrefix;
			this.densityPerKm2 = densityPerKm2;
			this.avoidTags = avoidTags;
		}

		@Override
		public Id id() {
			return id;
		}

		@Override
		public int phase() {
			return phase;
		}

		@Override
		public Set<Id> produces() {
			return Set.of(type);
		}

		/** Parameters of a new feature, drawn from the stream. The anchor is already known. */
		abstract Feature sample(String featureId, double x, double z, Rng rng, GeneratorContext ctx);

		/** What the place has to fulfil. */
		abstract List<ConditionSpec> conditions(Feature candidate, GeneratorContext ctx);

		/**
		 * Whether the conditions are also written into the feature. Features that shape the terrain themselves must not: after
		 * the shaping their conditions would see their own basin or hill, and a failure would remove a feature whose terrain stays.
		 */
		boolean attachConditions() {
			return false;
		}

		@Override
		public List<Feature> generate(GeneratorContext ctx) {
			if (ctx.blocked(type)) {
				return List.of(); // the generator can produce more than its main type: blocking the main type stops it
			}
			FeatureType featureType = ctx.featureType(type).orElseThrow();
			Rng rng = ctx.random("scatter");
			double half = ctx.worldSize() / 2.0;
			double areaKm2 = (double) ctx.worldSize() * ctx.worldSize() / 1e6;
			double wanted = densityPerKm2 * areaKm2;
			int count = (int) Math.floor(wanted);
			if (rng.nextDouble() < wanted - count) {
				count++;
			}
			List<Feature> placed = new ArrayList<>();
			int serial = 0;
			long attempts = (long) count * ATTEMPTS;
			for (long a = 0; a < attempts && placed.size() < count; a++) {
				double x = (rng.nextDouble() * 2 - 1) * (half - 1);
				double z = (rng.nextDouble() * 2 - 1) * (half - 1);
				double keep = rng.nextDouble();
				String featureId = idPrefix + "_" + String.format("%04d", serial + 1);
				while (ctx.features().byId(featureId).isPresent()) {
					serial++;
					featureId = idPrefix + "_" + String.format("%04d", serial + 1);
				}
				Feature candidate = sample(featureId, x, z, rng, ctx);
				double r = radiusOf(candidate);
				// Keep the whole feature inside the world, so that its shape does not fall off the edge
				if (Math.abs(x) + r >= half || Math.abs(z) + r >= half) {
					continue;
				}
				if (crowded(candidate, r, placed, ctx, featureType)) {
					continue;
				}
				List<ConditionSpec> specs = conditions(candidate, ctx);
				ConditionResult result = ctx.evaluate(candidate, specs);
				if (!result.ok() || keep >= result.weight()) {
					continue;
				}
				placed.add(attachConditions() ? candidate.withConditions(specs) : candidate);
				serial++;
			}
			if (placed.size() < count) {
				ctx.messages().add(Message.warning("", ctx.generatorId(),
						LocalizedText.of("generation.shortfall", type.toString(), Integer.toString(placed.size()), Integer.toString(count))));
			}
			return placed;
		}

		/** Whether the candidate would touch a feature with one of the tags to avoid (hand-placed, earlier, or placed just now). */
		private boolean crowded(Feature candidate, double radius, List<Feature> placed, GeneratorContext ctx, FeatureType mine) {
			Geometry g = candidate.geometry();
			double reach = radius + 400; // generous: the index works on bounds with their influence
			for (PlacedFeature other : ctx.features().query(g.bounds().expand(reach))) {
				FeatureType t = ctx.featureType(other.feature().type()).orElse(null);
				if (t != null && avoids(t) && GeometryMath.distance(g, other.geometry()) < radius + radiusOf(other.feature())) {
					return true;
				}
			}
			for (Feature other : placed) {
				if (avoids(mine) && GeometryMath.distance(g, other.geometry()) < radius + radiusOf(other)) {
					return true;
				}
			}
			return false;
		}

		private boolean avoids(FeatureType t) {
			for (String tag : t.tags()) {
				if (avoidTags.contains(tag)) {
					return true;
				}
			}
			return false;
		}

		Feature base(String featureId, double x, double z, Map<String, ParamValue> params) {
			return Feature.create(featureId, type, new Geometry.PointGeom(Math.round(x * 10) / 10.0, Math.round(z * 10) / 10.0))
					.withParams(new TreeMap<>(params))
					.withOrigin(Feature.Origin.generated(id.toString()));
		}
	}

	/** Hills on land and in shallow water. Hills may overlap each other, but keep away from water and settlements. */
	static final class Hills extends Scatter {
		Hills() {
			super(HILLS, Tiers.phaseOf(Tiers.DETAIL), BaseFeatures.HILL, "hill", 0.6, Set.of("water", "settlement"));
		}

		@Override
		Feature sample(String featureId, double x, double z, Rng rng, GeneratorContext ctx) {
			double u = rng.nextDouble();
			double radius = round(60 + 190 * u * u);
			double height = round(radius * (0.12 + 0.2 * rng.nextDouble()));
			return base(featureId, x, z, Map.of("radius", num(radius), "height", num(height)));
		}

		@Override
		List<ConditionSpec> conditions(Feature candidate, GeneratorContext ctx) {
			double sea = ctx.document().dimensions().seaLevel();
			return List.of(condition(BaseConditions.HEIGHT_RANGE, "min", sea - 5, "max", 2048));
		}
	}

	/** Lakes on gentle land above the sea. Their weight falls with the slope. */
	static final class Lakes extends Scatter {
		Lakes() {
			super(LAKES, Tiers.phaseOf(Tiers.DETAIL), BaseFeatures.LAKE, "lake", 0.25, Set.of("water", "settlement", "landform"));
		}

		@Override
		Feature sample(String featureId, double x, double z, Rng rng, GeneratorContext ctx) {
			double radius = round(15 + 55 * rng.nextDouble());
			double depth = round(3 + 7 * rng.nextDouble());
			return base(featureId, x, z, Map.of("radius", num(radius), "depth", num(depth)));
		}

		@Override
		List<ConditionSpec> conditions(Feature candidate, GeneratorContext ctx) {
			double sea = ctx.document().dimensions().seaLevel();
			return List.of(
					condition(BaseConditions.HEIGHT_RANGE, "min", sea + 4, "max", sea + 70),
					condition(BaseConditions.GENTLE_SLOPE, "max_slope", 0.35, "sample_distance", radiusOf(candidate)));
		}
	}

	/** Villages on gentle land near water (lakes of phase 2 or the sea). */
	static final class Villages extends Scatter {
		Villages() {
			super(VILLAGES, Tiers.phaseOf(Tiers.SETTLEMENT), BaseFeatures.VILLAGE, "village", 0.12, Set.of("water", "settlement"));
		}

		@Override
		public Set<Id> produces() {
			return Set.of(BaseFeatures.VILLAGE, BaseFeatures.SMITH);
		}

		/** A village comes with a smith at a random spot inside; the smith needs a market, which the core creates. */
		@Override
		Feature sample(String featureId, double x, double z, Rng rng, GeneratorContext ctx) {
			double radius = round(50 + 70 * rng.nextDouble());
			Feature village = base(featureId, x, z, Map.of("radius", num(radius)));
			double angle = rng.nextDouble() * 2 * Math.PI;
			double distance = radius * (0.3 + 0.3 * rng.nextDouble());
			double dx = round(Math.cos(angle) * distance);
			double dz = round(Math.sin(angle) * distance);
			if (!ctx.blocked(BaseFeatures.SMITH) && !ctx.underwater(x + dx, z + dz)) {
				Feature smith = Feature.create(featureId + "/smithy", BaseFeatures.SMITH, new Geometry.PointGeom(dx, dz))
						.withOrigin(Feature.Origin.generated(ctx.generatorId()));
				return village.withChildren(List.of(smith));
			}
			return village;
		}

		@Override
		List<ConditionSpec> conditions(Feature candidate, GeneratorContext ctx) {
			double sea = ctx.document().dimensions().seaLevel();
			return List.of(
					condition(BaseConditions.HEIGHT_RANGE, "min", sea + 3, "max", sea + 90),
					condition(BaseConditions.GENTLE_SLOPE, "max_slope", 0.25, "sample_distance", round(radiusOf(candidate) / 2)),
					ConditionSpec.of(BaseConditions.NEAR_WATER, Map.of("max_distance", num(500))));
		}

		/** A village only shapes the ground under its plots, after the resolution: its conditions stay valid in the final plan. */
		@Override
		boolean attachConditions() {
			return true;
		}
	}
}
