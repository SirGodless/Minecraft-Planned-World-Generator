package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.stage.ShapeContext;
import io.github.sirgodless.plannedworld.api.stage.TerrainShaper;
import io.github.sirgodless.plannedworld.base.grid.CellMap;
import java.util.OptionalDouble;

/**
 * River along a line (design doc, section 16, items 19 and 20). The water level only falls, and at
 * most by {@code max_gradient} per block. If the terrain does not follow, the river cuts in
 * (gorge) or the banks are raised into a dam, by at most {@code max_fill} blocks. If it gets steeper,
 * the level falls more strongly and the river reports it. Start and end need anchors (spring or lake,
 * lake or sea), otherwise there is a warning.
 */
public final class RiverShaper implements TerrainShaper {

	private static final int SMOOTH_WINDOW = 4;
	private static final double MAX_BANK = 80;

	@Override
	public void shape(ShapeContext ctx, PlacedFeature pf) {
		Feature f = pf.feature();
		FeatureType t = ctx.featureType(f.type()).orElseThrow();
		String source = t.id().namespace();
		double widthDefault = t.numberParam(f, "width");
		double depth = t.numberParam(f, "depth");
		double bank = t.numberParam(f, "bank_width");
		double maxGradient = t.numberParam(f, "max_gradient");
		double maxFill = t.numberParam(f, "max_fill");
		double maxCut = t.numberParam(f, "max_cut");
		double anchorDistance = t.numberParam(f, "anchor_distance");
		double influence = t.influence(f);
		int sea = ctx.document().dimensions().seaLevel();

		Corridor.Samples s = Corridor.resample((Geometry.Polyline) pf.geometry(), widthDefault);
		int n = s.count();
		double[] g = new double[n];
		for (int k = 0; k < n; k++) {
			g[k] = ctx.groundHeight(s.x()[k], s.z()[k]);
		}
		g = Corridor.smooth(g, SMOOTH_WINDOW);

		// anchors
		Anchor start = anchor(ctx, pf, s.x()[0], s.z()[0], anchorDistance, "water_source");
		OptionalDouble startLevel = start == null ? OptionalDouble.empty() : OptionalDouble.of(start.level());
		if (startLevel.isEmpty()) {
			ctx.messages().add(Message.warning(f.id(), source, LocalizedText.of("river.no_start_anchor", f.id(), Long.toString(Math.round(anchorDistance)))));
		}
		Anchor sink = anchor(ctx, pf, s.x()[n - 1], s.z()[n - 1], anchorDistance, "water_sink");
		OptionalDouble sinkLevel = sink == null ? OptionalDouble.empty() : OptionalDouble.of(sink.level());
		boolean atSea = g[n - 1] <= sea + 2;
		if (sinkLevel.isEmpty() && !atSea) {
			ctx.messages().add(Message.warning(f.id(), source, LocalizedText.of("river.no_end_anchor", f.id(), Long.toString(Math.round(anchorDistance)))));
		}
		double endFloor = sinkLevel.isPresent() ? sinkLevel.getAsDouble() : (atSea ? sea : -Double.MAX_VALUE);

		// Water level: only falling, with limited gradient and limited dam
		double[] level = new double[n];
		level[0] = startLevel.isPresent() ? startLevel.getAsDouble() : Math.floor(g[0]);
		if (endFloor > level[0]) {
			// The end is higher than the start: water cannot flow uphill. The river does not fall below the start.
			ctx.messages().add(Message.warning(f.id(), source, LocalizedText.of("river.uphill", f.id(),
					Long.toString(Math.round(level[0])), Long.toString(Math.round(endFloor)))));
			endFloor = level[0];
		}
		for (int k = 1; k < n; k++) {
			double w = Math.min(level[k - 1], Math.floor(g[k]));
			w = Math.max(w, level[k - 1] - maxGradient * Corridor.STEP);
			if (w - g[k] > maxFill) {
				w = g[k] + maxFill;
			}
			w = Math.max(w, endFloor);
			level[k] = Math.min(w, level[k - 1]);
		}
		if (sink != null && sink.footprint() > 0) {
			// In the edge area of the target water body the river lies at its level. Before that it falls at most with
			// the permitted gradient to this value, otherwise its water would stay above the crest of the water body.
			double reach = sink.footprint() + bank + Banks.CREST + 1;
			for (int k = n - 1; k >= 0; k--) {
				double d = Math.hypot(s.x()[k] - sink.x(), s.z()[k] - sink.z());
				if (d <= reach + Math.max(0.5, s.width()[k] / 2)) {
					level[k] = endFloor;
				} else if (k < n - 1) {
					level[k] = Math.min(level[k], level[k + 1] + maxGradient * Corridor.STEP);
				}
			}
		}
		int steep = 0;
		double deepest = 0;
		for (int k = 0; k < n; k++) {
			if (level[k] - g[k] > maxFill + 1e-9) {
				steep++;
			}
			deepest = Math.max(deepest, g[k] - level[k]);
		}
		if (steep > 0) {
			ctx.messages().add(Message.warning(f.id(), source, LocalizedText.of("river.steep", f.id(), Integer.toString(steep), Long.toString(Math.round(maxFill)))));
		}
		if (deepest > maxCut) {
			ctx.messages().add(Message.warning(f.id(), source, LocalizedText.of("river.deep_cut", f.id(), Long.toString(Math.round(deepest)), Long.toString(Math.round(maxCut)))));
		}

		// strip around the river
		double[] halfWidth = new double[n];
		double[] bankWidth = new double[n];
		double[] radius = new double[n];
		for (int k = 0; k < n; k++) {
			halfWidth[k] = Math.max(0.5, s.width()[k] / 2);
			double b = Math.min(MAX_BANK, bank + 1.5 * Math.abs(g[k] - level[k]));
			b = Math.max(1, Math.min(b, influence - halfWidth[k] - Banks.CREST - 0.5));
			bankWidth[k] = b;
			radius[k] = halfWidth[k] + Banks.CREST + b;
		}
		CellMap cells = Corridor.scan(s, radius);
		cells.forEach((x, z, d, pos) -> {
			int l = (int) Math.floor(Corridor.at(level, pos) + 0.5);
			double hw = Corridor.at(halfWidth, pos);
			if (d <= hw) {
				Banks.channel(ctx, x, z, l, d / hw, depth);
			} else {
				// The bank takes the highest level nearby, so that at the edge of a step (level falls by 1)
				// a lower crest never lies next to higher water.
				int lb = (int) Math.floor(Corridor.at(level, Math.max(0, pos - 1)) + 0.5);
				Banks.bank(ctx, x, z, Math.max(l, lb), d - hw - Banks.CREST, Corridor.at(bankWidth, pos));
			}
		});
	}

	/** Anchor: water level of the water body, its position and, if round, the radius including the crest. */
	private record Anchor(double level, double x, double z, double footprint) {
	}

	/** Nearest feature with the tag near the point with a known level, otherwise {@code null}. With a tie the ID wins. */
	private static Anchor anchor(ShapeContext ctx, PlacedFeature river, double x, double z, double distance, String tag) {
		Geometry.PointGeom point = new Geometry.PointGeom(x, z);
		PlacedFeature best = null;
		double bestDist = Double.MAX_VALUE;
		for (PlacedFeature other : ctx.features().query(new Box(x - distance, z - distance, x + distance, z + distance))) {
			if (other.feature().id().equals(river.feature().id())) {
				continue;
			}
			FeatureType type = ctx.featureType(other.feature().type()).orElse(null);
			if (type == null || !type.tags().contains(tag) || ctx.attribute(other.feature().id(), "level").isEmpty()) {
				continue;
			}
			double d = GeometryMath.distance(point, other.geometry());
			if (d <= distance && (d < bestDist || (d == bestDist && other.feature().id().compareTo(best.feature().id()) < 0))) {
				best = other;
				bestDist = d;
			}
		}
		if (best == null) {
			return null;
		}
		double level = ctx.attribute(best.feature().id(), "level").getAsDouble();
		FeatureType type = ctx.featureType(best.feature().type()).orElseThrow();
		boolean round = type.params().stream().anyMatch(p -> p.name().equals("radius"));
		if (best.geometry() instanceof Geometry.PointGeom c && round) {
			double r = type.numberParam(best.feature(), "radius");
			boolean hasIrr = type.params().stream().anyMatch(p -> p.name().equals("irregularity"));
			double irr = hasIrr ? type.numberParam(best.feature(), "irregularity") : 0;
			return new Anchor(level, c.x(), c.z(), r * (1 + irr) + Banks.CREST);
		}
		return new Anchor(level, x, z, 0);
	}
}
