package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.FeatureType.ParamKind;
import io.github.sirgodless.plannedworld.api.model.FeatureType.ParamSpec;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import java.util.List;
import java.util.Set;

/** The conditions of the base extension (design doc, section 6): near water, height range, temperature range, near a feature. */
public final class BaseConditions {

	public static final Id NEAR_WATER = new Id("plannedworld", "near_water");
	public static final Id HEIGHT_RANGE = new Id("plannedworld", "height_range");
	static final Id TEMPERATURE_RANGE = new Id("plannedworld", "temperature_range");
	static final Id NEAR_FEATURE = new Id("plannedworld", "near_feature");
	public static final Id GENTLE_SLOPE = new Id("plannedworld", "gentle_slope");

	private BaseConditions() {
	}

	static List<Condition> all() {
		return List.of(new NearWater(), new HeightRange(), new TemperatureRange(), new NearFeature(), new GentleSlope());
	}

	private static String fmt(double v) {
		return Long.toString(Math.round(v));
	}

	/** A body of water with at least {@code min_area} square blocks lies within {@code max_distance} blocks. */
	static final class NearWater implements Condition {
		@Override
		public Id id() {
			return NEAR_WATER;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(ParamSpec.number("max_distance", 0, 5000, 60), ParamSpec.number("min_area", 0, 1e12, 0));
		}

		@Override
		public Set<Id> readsFields() {
			return Set.of(StandardFields.WATER_BODY_AREA);
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double maxDistance = number(spec, "max_distance");
			double minArea = number(spec, "min_area");
			FieldGrid area = ctx.field(StandardFields.WATER_BODY_AREA);
			int cell = area.cellBlocks();
			double half = ctx.document().worldSize() / 2.0;
			double reach = maxDistance + cell * 0.71;
			int n = area.cellsPerSide();
			int x0 = Math.max(0, (int) Math.floor((ctx.x() - reach + half) / cell));
			int x1 = Math.min(n - 1, (int) Math.floor((ctx.x() + reach + half) / cell));
			int z0 = Math.max(0, (int) Math.floor((ctx.z() - reach + half) / cell));
			int z1 = Math.min(n - 1, (int) Math.floor((ctx.z() + reach + half) / cell));
			double best = Double.POSITIVE_INFINITY;
			double bestArea = 0;
			for (int cz = z0; cz <= z1; cz++) {
				for (int cx = x0; cx <= x1; cx++) {
					double a = area.get(cx, cz);
					if (a <= 0) {
						continue;
					}
					double dx = -half + (cx + 0.5) * cell - ctx.x();
					double dz = -half + (cz + 0.5) * cell - ctx.z();
					double d = Math.sqrt(dx * dx + dz * dz);
					if (a >= minArea && d <= maxDistance + cell * 0.71 && d < best) {
						best = d;
						bestArea = a;
					}
				}
			}
			if (best == Double.POSITIVE_INFINITY) {
				return ConditionResult.fail(LocalizedText.of("condition.near_water.failed", fmt(maxDistance), fmt(minArea)));
			}
			return ConditionResult.pass();
		}
	}

	/** The ground height (block of the surface) lies in the range. */
	static final class HeightRange implements Condition {
		@Override
		public Id id() {
			return HEIGHT_RANGE;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(ParamSpec.number("min", -2048, 2048, -2048), ParamSpec.number("max", -2048, 2048, 2048));
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double min = number(spec, "min");
			double max = number(spec, "max");
			double h = ctx.groundHeight(ctx.x(), ctx.z());
			if (h < min || h > max) {
				return ConditionResult.fail(LocalizedText.of("condition.height_range.failed", fmt(h), fmt(min), fmt(max)));
			}
			return ConditionResult.pass();
		}
	}

	/** The temperature (0 cold, 1 hot) lies in the range. */
	static final class TemperatureRange implements Condition {
		@Override
		public Id id() {
			return TEMPERATURE_RANGE;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(ParamSpec.number("min", 0, 1, 0), ParamSpec.number("max", 0, 1, 1));
		}

		@Override
		public Set<Id> readsFields() {
			return Set.of(StandardFields.TEMPERATURE);
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double min = number(spec, "min");
			double max = number(spec, "max");
			double t = ctx.field(StandardFields.TEMPERATURE).sample(ctx.x(), ctx.z());
			if (t < min || t > max) {
				return ConditionResult.fail(LocalizedText.of("condition.temperature_range.failed", String.format(java.util.Locale.ROOT, "%.2f", t),
						String.format(java.util.Locale.ROOT, "%.2f", min), String.format(java.util.Locale.ROOT, "%.2f", max)));
			}
			return ConditionResult.pass();
		}
	}

	/**
	 * The ground is not steeper than {@code max_slope} (rise per block), measured over {@code sample_distance} blocks to
	 * each side. The weight falls linearly from 1 on flat ground to 0 at the limit, so flatter places are more likely in the random
	 * mode.
	 */
	static final class GentleSlope implements Condition {
		@Override
		public Id id() {
			return GENTLE_SLOPE;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(ParamSpec.number("max_slope", 0.01, 4, 0.3), ParamSpec.number("sample_distance", 1, 200, 12));
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double max = number(spec, "max_slope");
			double d = number(spec, "sample_distance");
			double x = ctx.x();
			double z = ctx.z();
			double slope = Math.max(Math.abs(ctx.groundHeight(x + d, z) - ctx.groundHeight(x - d, z)),
					Math.abs(ctx.groundHeight(x, z + d) - ctx.groundHeight(x, z - d))) / (2 * d);
			if (slope > max) {
				return ConditionResult.fail(LocalizedText.of("condition.gentle_slope.failed", String.format(java.util.Locale.ROOT, "%.2f", slope),
						String.format(java.util.Locale.ROOT, "%.2f", max)));
			}
			return ConditionResult.pass(1 - slope / max);
		}
	}

	/**
	 * Another feature lies within {@code max_distance} blocks. {@code target} is a type ID or {@code tag:<tag>}. The
	 * feature itself does not count.
	 */
	static final class NearFeature implements Condition {
		@Override
		public Id id() {
			return NEAR_FEATURE;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(
					new ParamSpec("target", ParamKind.TEXT, null, null, null, null, new ParamValue.Text("tag:water"), List.of()),
					ParamSpec.number("max_distance", 0, 5000, 100));
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			String target = text(spec, "target");
			double maxDistance = number(spec, "max_distance");
			PlacedFeature me = ctx.subject();
			Box box = me.geometry().bounds().expand(maxDistance);
			for (PlacedFeature other : ctx.features().query(box)) {
				if (other.feature().id().equals(me.feature().id())) {
					continue;
				}
				FeatureType t = ctx.featureType(other.feature().type()).orElse(null);
				boolean match = target.startsWith("tag:") ? t != null && t.tags().contains(target.substring(4))
						: other.feature().type().toString().equals(target);
				if (match && GeometryMath.distance(me.geometry(), other.geometry()) <= maxDistance) {
					return ConditionResult.pass();
				}
			}
			return ConditionResult.fail(LocalizedText.of("condition.near_feature.failed", target, fmt(maxDistance)));
		}
	}
}
