package io.github.sirgodless.plannedworld.base.settlement;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureType.ParamSpec;
import java.util.ArrayList;
import java.util.List;

/**
 * Queries for plot types of settlements (design doc, section 39): a plot of a given radius may exist at a point if there is no
 * water in or around it ({@link DryLand}) and the ground is flat enough to level ({@link FlatGround}). Both look at a circle
 * of the plot's radius around the point, as the plots of the first settlements are circles.
 */
public final class PlotConditions {

	public static final Id DRY_LAND = new Id("plannedworld", "dry_land");
	public static final Id FLAT_GROUND = new Id("plannedworld", "flat_ground");

	private PlotConditions() {
	}

	public static List<Condition> all() {
		return List.of(new DryLand(), new FlatGround());
	}

	/** No water at the point, on the circle {@code radius} around it and on the circle of the bank around the plot. */
	static final class DryLand implements Condition {
		@Override
		public Id id() {
			return DRY_LAND;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(ParamSpec.number("radius", 1, 500, 10));
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double r = number(spec, "radius");
			double outer = r + Plots.bank(r) + 2;
			double x = ctx.x();
			double z = ctx.z();
			boolean wet = ctx.underwater(x, z);
			for (int i = 0; i < Plots.SAMPLES && !wet; i++) {
				double a = 2 * Math.PI * i / Plots.SAMPLES;
				wet = ctx.underwater(x + r * StrictMath.cos(a), z + r * StrictMath.sin(a))
						|| ctx.underwater(x + outer * StrictMath.cos(a), z + outer * StrictMath.sin(a));
			}
			return wet ? ConditionResult.fail(LocalizedText.of("condition.dry_land.failed")) : ConditionResult.pass();
		}
	}

	/** The ground on the circle {@code radius} around the point deviates at most {@code max_change} blocks from its mean level. */
	static final class FlatGround implements Condition {
		@Override
		public Id id() {
			return FLAT_GROUND;
		}

		@Override
		public List<ParamSpec> params() {
			return List.of(ParamSpec.number("radius", 1, 500, 10), ParamSpec.number("max_change", 0, 200, 4));
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double r = number(spec, "radius");
			double max = number(spec, "max_change");
			List<double[]> samples = new ArrayList<>();
			samples.add(new double[] {ctx.x(), ctx.z()});
			for (int i = 0; i < Plots.SAMPLES; i++) {
				double a = 2 * Math.PI * i / Plots.SAMPLES;
				samples.add(new double[] {ctx.x() + r * StrictMath.cos(a), ctx.z() + r * StrictMath.sin(a)});
			}
			int level = Plots.level(ctx::groundHeight, samples);
			double change = Plots.deviation(ctx::groundHeight, samples, level);
			if (change > max) {
				return ConditionResult.fail(LocalizedText.of("condition.flat_ground.failed", Long.toString(Math.round(change)),
						Long.toString(Math.round(max))));
			}
			return ConditionResult.pass();
		}
	}
}
