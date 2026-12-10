package io.github.sirgodless.plannedworld.base.settlement;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.Contribution;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.Leveling;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.api.stage.StandardStages;
import io.github.sirgodless.plannedworld.base.shape.ShapeContextImpl;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Levels the terrain under the plots of the features that stand in them (design doc, sections 8 and 39). It runs after the
 * resolution: a feature with a {@link Leveling} that exists and lies in an existing plot levels the polygon of that plot. The
 * plot is a hard contribution to the level of its mean height with a soft transition around it; a surface block marks the
 * plot. If the terrain had to change more than the type allows (hand-placed feature), there is a warning.
 */
public final class PlotStage implements Stage {

	static final Id ID = new Id("plannedworld", "plots");

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> readsFields() {
		return Set.of(StandardFields.HEIGHT);
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(StandardFields.TERRAIN_TARGET, StandardFields.TERRAIN_WEIGHT, StandardFields.TERRAIN_PROTECT,
				StandardFields.WATER_LEVEL, StandardFields.SURFACE);
	}

	@Override
	public Set<Id> runsAfter() {
		return Set.of(StandardStages.RESOLVE);
	}

	private record Entry(ResolvedFeature feature, FeatureType type, Geometry.Polygon plot) {
	}

	@Override
	public void run(StageContext ctx) {
		List<Entry> entries = new ArrayList<>();
		for (ResolvedFeature rf : ctx.resolved().active()) {
			FeatureType t = ctx.featureType(rf.placed().feature().type()).orElse(null);
			if (t == null || t.leveling() == null || rf.placed().parentId() == null) {
				continue;
			}
			ResolvedFeature parent = ctx.resolved().byId(rf.placed().parentId()).orElse(null);
			if (parent != null && parent.active() && parent.placed().geometry() instanceof Geometry.Polygon polygon
					&& ctx.featureType(parent.placed().feature().type()).map(FeatureType::isPlotType).orElse(false)) {
				entries.add(new Entry(rf, t, polygon));
			}
		}
		entries.sort(Comparator.<Entry>comparingInt(e -> -e.type().priority()).thenComparing(e -> e.feature().placed().feature().id()));
		ShapeContextImpl shape = new ShapeContextImpl(ctx);
		for (Entry e : entries) {
			String id = e.feature().placed().feature().id();
			shape.begin(id);
			try {
				flatten(shape, ctx, id, e.type().leveling(), e.plot());
				shape.commit();
			} catch (RuntimeException ex) {
				shape.discard();
				ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, id, e.type().id().namespace(),
						LocalizedText.of("shape.failed", e.type().id().toString(), id, String.valueOf(ex.getMessage()))));
			}
		}
	}

	private static void flatten(ShapeContextImpl ctx, StageContext stage, String id, Leveling spec, Geometry.Polygon plot) {
		double r = Plots.equivalentRadius(plot);
		double bank = Plots.bank(r);
		double[] middle = interior(plot);
		List<double[]> samples = Plots.samples(plot, middle);
		int level = Plots.level(ctx::groundHeight, samples);
		double change = Plots.deviation(ctx::groundHeight, samples, level);
		if (change > spec.maxTerrainChange() + 0.5) {
			stage.messages().add(Message.warning(id, "plannedworld:base",
					LocalizedText.of("plot.terrain_change", id, Long.toString(Math.round(change)), Long.toString(Math.round(spec.maxTerrainChange())))));
		}
		Box b = plot.bounds();
		int x0 = (int) Math.floor(b.minX() - bank);
		int x1 = (int) Math.floor(b.maxX() + bank);
		int z0 = (int) Math.floor(b.minZ() - bank);
		int z1 = (int) Math.floor(b.maxZ() + bank);
		for (int z = z0; z <= z1; z++) {
			for (int x = x0; x <= x1; x++) {
				double px = x + 0.5;
				double pz = z + 0.5;
				boolean inside = GeometryMath.contains(plot, px, pz);
				double d = Plots.distanceToOutline(plot, px, pz);
				if (!inside && d > bank) {
					continue;
				}
				double w = 1;
				if (!inside) {
					double t = d / bank;
					w = 1 - t * t * (3 - 2 * t);
				}
				if (w < 0.02) {
					continue;
				}
				ctx.contribute(x, z, Contribution.replace(level, w, 1.0));
				if (spec.surfaceBlock() != 0 && inside && d >= r * 0.15) {
					ctx.setSurface(x, z, spec.surfaceBlock());
				}
			}
		}
	}

	/** The origin of the shape of the plot if it lies inside, otherwise the middle of the bounds (as good as any for the sampling). */
	private static double[] interior(Geometry.Polygon plot) {
		if (plot.shape() != null && GeometryMath.contains(plot, plot.shape().anchorX(), plot.shape().anchorZ())) {
			return new double[] {plot.shape().anchorX(), plot.shape().anchorZ()};
		}
		Box b = plot.bounds();
		return new double[] {(b.minX() + b.maxX()) / 2, (b.minZ() + b.maxZ()) / 2};
	}
}
