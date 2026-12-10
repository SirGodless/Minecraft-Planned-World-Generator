package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.field.Contribution;
import io.github.sirgodless.plannedworld.api.stage.ShapeContext;

/** Banks of water bodies: crest at water height, then a soft transition into the natural terrain. */
final class Banks {

	/** Width of the crest directly at the water in blocks. */
	static final double CREST = 2.0;

	private Banks() {
	}

	/**
	 * Contribution of a cell on the bank. {@code level} is the water level (water fills up to {@code level - 1}),
	 * {@code over} the distance behind the crest, {@code width} the width of the transition. The crest lies at
	 * {@code level - 1}, so the water cannot run out sideways. On low terrain the crest is a
	 * dam, on high terrain a notch. Further out the fine detail returns (weight falls to 0).
	 */
	static void bank(ShapeContext ctx, int x, int z, int level, double over, double width) {
		double u = over <= 0 ? 0 : over / width;
		if (u > 1) {
			return;
		}
		double g = ctx.groundHeight(x + 0.5, z + 0.5);
		double s = Corridor.smoothstep(u);
		double target = (level - 1) * (1 - s) + g * s;
		double w = u <= 0.55 ? 1 : 1 - Corridor.smoothstep((u - 0.55) / 0.45);
		ctx.contribute(x, z, Contribution.replace(target, w, u == 0 ? 1.0 : 0.3));
	}

	/** Contribution of a cell in the water: bed with a parabolic cross section, water up to {@code level - 1}. */
	static void channel(ShapeContext ctx, int x, int z, int level, double relative, double depth) {
		double bed = (level - 1) - depth * (1 - relative * relative);
		ctx.contribute(x, z, Contribution.replace(bed, 1, 1));
		if (ctx.protection(x, z) < 0.999) {
			ctx.setWater(x, z, level);
		}
	}
}
