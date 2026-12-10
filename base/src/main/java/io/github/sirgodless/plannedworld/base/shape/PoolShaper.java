package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.stage.ShapeContext;
import io.github.sirgodless.plannedworld.api.stage.TerrainShaper;

/**
 * Lake and spring: a basin with an irregular edge. The water level is at the lowest point of the
 * rim, so the water cannot overflow there. The result is available as attribute {@code level} for rivers.
 */
public final class PoolShaper implements TerrainShaper {

	private static final int RING = 32;

	@Override
	public void shape(ShapeContext ctx, PlacedFeature pf) {
		Feature f = pf.feature();
		FeatureType t = ctx.featureType(f.type()).orElseThrow();
		double r = t.numberParam(f, "radius");
		double depth = t.numberParam(f, "depth");
		double bank = t.numberParam(f, "bank_width");
		double irr = t.numberParam(f, "irregularity");
		double influence = t.influence(f);
		Geometry.PointGeom p = (Geometry.PointGeom) pf.geometry();

		// Edge: three harmonics with phase and strength from the random stream of the feature
		Rng rng = ctx.randomFor(f.id());
		double[] amp = new double[3];
		double[] phase = new double[3];
		double ampSum = 0;
		for (int i = 0; i < 3; i++) {
			amp[i] = (0.4 + 0.6 * rng.nextDouble()) / (i + 2);
			phase[i] = rng.nextDouble() * 2 * Math.PI;
			ampSum += amp[i];
		}
		double outer = r * (1 + irr);

		// Water level: lowest point of the rim
		double minRim = Double.MAX_VALUE;
		double maxRim = -Double.MAX_VALUE;
		for (int i = 0; i < RING; i++) {
			double a = 2 * Math.PI * i / RING;
			double g = ctx.groundHeight(p.x() + (outer + Banks.CREST + 1) * StrictMath.cos(a), p.z() + (outer + Banks.CREST + 1) * StrictMath.sin(a));
			minRim = Math.min(minRim, g);
			maxRim = Math.max(maxRim, g);
		}
		int level = (int) Math.floor(minRim);
		ctx.setAttribute(f.id(), "level", level);
		double width = Math.min(Math.max(1, bank + 1.5 * Math.max(0, maxRim - level)), Math.max(1, influence - outer - Banks.CREST - 0.5));

		double reach = outer + Banks.CREST + width;
		int x0 = (int) Math.floor(p.x() - reach);
		int x1 = (int) Math.floor(p.x() + reach);
		int z0 = (int) Math.floor(p.z() - reach);
		int z1 = (int) Math.floor(p.z() + reach);
		for (int z = z0; z <= z1; z++) {
			double dz = z + 0.5 - p.z();
			for (int x = x0; x <= x1; x++) {
				double dx = x + 0.5 - p.x();
				double d = Math.sqrt(dx * dx + dz * dz);
				double theta = StrictMath.atan2(dz, dx);
				double n = 0;
				for (int i = 0; i < 3; i++) {
					n += amp[i] * StrictMath.sin((i + 2) * theta + phase[i]);
				}
				double rr = r * (1 + irr * n / ampSum);
				if (d <= rr) {
					Banks.channel(ctx, x, z, level, d / rr, depth);
				} else {
					Banks.bank(ctx, x, z, level, d - rr - Banks.CREST, width);
				}
			}
		}
	}
}
