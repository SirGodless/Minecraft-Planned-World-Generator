package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.Contribution;
import io.github.sirgodless.plannedworld.api.Feature;
import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.PlacedFeature;
import io.github.sirgodless.plannedworld.api.ShapeContext;
import io.github.sirgodless.plannedworld.api.TerrainShaper;

/**
 * Strasse: folgt dem Gelaende mit begrenzter Steigung ({@code max_grade}), die Fahrbahn ist quer eben, die
 * Boeschungen gehen weich ins Gelaende ueber. Wasser hat Vorrang (Furt): Dort wirkt die Strasse nicht aufs
 * Gelaende, nur ihr Belag liegt auf dem Grund.
 */
final class RoadShaper implements TerrainShaper {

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

		// Hoehe der Fahrbahn: dem Gelaende folgen, aber hoechstens mit der erlaubten Steigung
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
