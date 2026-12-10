package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.field.Contribution;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.stage.ShapeContext;
import io.github.sirgodless.plannedworld.api.stage.TerrainShaper;
import io.github.sirgodless.plannedworld.base.grid.CellMap;

/**
 * Road: follows the terrain with limited slope ({@code max_grade}), the carriageway is level across, the
 * embankments blend softly into the terrain. Water has priority (ford): there the road does not affect the
 * terrain, only its surface lies on the ground.
 */
public final class RoadShaper implements TerrainShaper {

	private static final int SMOOTH_WINDOW = 4;
	private static final double MAX_BANK = 60;

	@Override
	public void shape(ShapeContext ctx, PlacedFeature pf) {
		Feature f = pf.feature();
		FeatureType t = ctx.featureType(f.type()).orElseThrow();
		double widthDefault = t.numberParam(f, "width");
		double grade = t.numberParam(f, "max_grade");
		double bank = t.numberParam(f, "bank_width");
		int block = surfaceBlock(t.choiceParam(f, "surface"));
		double influence = t.influence(f);

		Corridor.Samples s = Corridor.resample((Geometry.Polyline) pf.geometry(), widthDefault);
		int n = s.count();
		double[] g = new double[n];
		for (int k = 0; k < n; k++) {
			g[k] = ctx.groundHeight(s.x()[k], s.z()[k]);
		}
		g = Corridor.smooth(g, SMOOTH_WINDOW);

		// Height of the carriageway: follow the terrain, but at most with the permitted slope
		double step = grade * Corridor.STEP;
		double[] h = g.clone();
		for (int k = 1; k < n; k++) {
			h[k] = Math.min(h[k - 1] + step, Math.max(h[k - 1] - step, h[k]));
		}
		for (int k = n - 2; k >= 0; k--) {
			h[k] = Math.min(h[k + 1] + step, Math.max(h[k + 1] - step, h[k]));
		}

		double[] halfWidth = new double[n];
		double[] bankWidth = new double[n];
		double[] radius = new double[n];
		for (int k = 0; k < n; k++) {
			halfWidth[k] = Math.max(0.5, s.width()[k] / 2);
			double b = Math.min(MAX_BANK, bank + 1.5 * Math.abs(g[k] - h[k]));
			b = Math.max(1, Math.min(b, influence - halfWidth[k] - 0.5));
			bankWidth[k] = b;
			radius[k] = halfWidth[k] + b;
		}
		CellMap cells = Corridor.scan(s, radius);
		cells.forEach((x, z, d, pos) -> {
			double hh = Corridor.at(h, pos);
			double hw = Corridor.at(halfWidth, pos);
			if (d <= hw) {
				ctx.contribute(x, z, Contribution.replace(hh, 1, 0.5));
				ctx.setSurface(x, z, block);
			} else {
				double u = (d - hw) / Corridor.at(bankWidth, pos);
				if (u > 1) {
					return;
				}
				double ground = ctx.groundHeight(x + 0.5, z + 0.5);
				double sm = Corridor.smoothstep(u);
				double w = u <= 0.55 ? 1 : 1 - Corridor.smoothstep((u - 0.55) / 0.45);
				ctx.contribute(x, z, Contribution.replace(hh * (1 - sm) + ground * sm, w, u <= 0.55 ? 0.3 : 0));
			}
		});
	}

	private static int surfaceBlock(String name) {
		return switch (name) {
			case "gravel" -> Blocks.GRAVEL;
			case "cobblestone" -> Blocks.COBBLESTONE;
			default -> Blocks.DIRT_PATH;
		};
	}
}
