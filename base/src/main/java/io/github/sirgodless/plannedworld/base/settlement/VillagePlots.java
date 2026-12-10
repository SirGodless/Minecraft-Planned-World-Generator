package io.github.sirgodless.plannedworld.base.settlement;

import io.github.sirgodless.plannedworld.api.generate.PlotContext;
import io.github.sirgodless.plannedworld.api.generate.PlotProvider;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.PlotRequest;
import java.util.Optional;

/**
 * Plots of a village: rings around the center of the village. The kind of the plot gives the order: {@code center}
 * (from inside to outside), {@code inner} (like {@code center}, but without the middle) and {@code outskirts} (from outside to
 * inside). Within a ring the start angle comes from the random stream of the requesting feature, so the
 * result does not depend on the order of other requests. A candidate counts if it lies inside the radius of the
 * village, keeps its distance to the plots already taken, has no water in or around the plot, has terrain
 * that the feature may level, and the conditions of the feature hold there.
 */
public final class VillagePlots implements PlotProvider {

	/** Free space between two plots. */
	static final double GAP = 4;

	@Override
	public Optional<Plot> place(PlotContext ctx) {
		PlotRequest req = ctx.request();
		Geometry.PointGeom center = (Geometry.PointGeom) ctx.parent().geometry();
		double radius = ctx.parentType().numberParam(ctx.parent().feature(), "radius");
		double r = req.radius();
		double step = Math.max(2 * r + GAP, 10);
		int rings = (int) Math.floor((radius - r) / step);
		if (rings < 0) {
			return Optional.empty();
		}
		Rng rng = ctx.rng();
		double start = rng.nextDouble() * 2 * Math.PI;
		boolean outside = req.spec().kind().equals("outskirts");
		boolean skipMiddle = req.spec().kind().equals("inner");
		for (int i = 0; i <= rings; i++) {
			int k = outside ? rings - i : i;
			if (k == 0 && skipMiddle) {
				continue;
			}
			double d = k * step;
			int n = k == 0 ? 1 : Math.max(6, (int) Math.floor(2 * Math.PI * d / step));
			for (int j = 0; j < n; j++) {
				double a = start + 2 * Math.PI * j / n;
				double x = center.x() + d * StrictMath.cos(a);
				double z = center.z() + d * StrictMath.sin(a);
				if (accepts(ctx, x, z, r, req.spec().maxTerrainChange())) {
					return Optional.of(new Plot(x, z, r, req.spec().kind()));
				}
			}
		}
		return Optional.empty();
	}

	private static boolean accepts(PlotContext ctx, double x, double z, double r, double maxChange) {
		for (Plot t : ctx.taken()) {
			double dx = x - t.x();
			double dz = z - t.z();
			if (Math.sqrt(dx * dx + dz * dz) < t.radius() + r + GAP) {
				return false;
			}
		}
		double outer = r + Plots.bank(r) + 2;
		if (ctx.underwater(x, z)) {
			return false;
		}
		for (int i = 0; i < Plots.SAMPLES; i++) {
			double a = 2 * Math.PI * i / Plots.SAMPLES;
			if (ctx.underwater(x + r * StrictMath.cos(a), z + r * StrictMath.sin(a))
					|| ctx.underwater(x + outer * StrictMath.cos(a), z + outer * StrictMath.sin(a))) {
				return false;
			}
		}
		int level = Plots.level(ctx::groundHeight, x, z, r);
		if (Plots.deviation(ctx::groundHeight, x, z, r, level) > maxChange) {
			return false;
		}
		return ctx.conditionsHold(x, z);
	}
}
