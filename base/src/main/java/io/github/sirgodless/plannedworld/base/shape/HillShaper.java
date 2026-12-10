package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.field.Contribution;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.stage.ShapeContext;
import io.github.sirgodless.plannedworld.api.stage.TerrainShaper;

/** Hill (or depression with negative height): smooth bell shape, added to the base height. */
public final class HillShaper implements TerrainShaper {

	@Override
	public void shape(ShapeContext ctx, PlacedFeature pf) {
		Feature f = pf.feature();
		FeatureType t = ctx.featureType(f.type()).orElseThrow();
		double r = t.numberParam(f, "radius");
		double h = t.numberParam(f, "height");
		Geometry.PointGeom p = (Geometry.PointGeom) pf.geometry();
		int x0 = (int) Math.floor(p.x() - r);
		int x1 = (int) Math.floor(p.x() + r);
		int z0 = (int) Math.floor(p.z() - r);
		int z1 = (int) Math.floor(p.z() + r);
		for (int z = z0; z <= z1; z++) {
			double dz = z + 0.5 - p.z();
			for (int x = x0; x <= x1; x++) {
				double dx = x + 0.5 - p.x();
				double q = 1 - (dx * dx + dz * dz) / (r * r);
				if (q <= 0) {
					continue;
				}
				double bell = q * q;
				if (bell < 1e-3) {
					continue;
				}
				ctx.contribute(x, z, Contribution.add(h, bell, 0.5));
			}
		}
	}
}
