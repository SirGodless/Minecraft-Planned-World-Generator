package io.github.sirgodless.plannedworld.base.settlement;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.Contribution;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.PlotSpec;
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
 * Levels the terrain under the plots of the features that exist (design doc, section 8). It runs after the resolution:
 * only active features with a plot are leveled. The plot is a hard contribution to the level of its mean
 * height with a soft transition around it; a surface block marks the plot. If the terrain had to change more than
 * the type allows (hand-placed feature), there is a warning.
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

	private record Entry(ResolvedFeature feature, FeatureType type, Plot plot) {
	}

	@Override
	public void run(StageContext ctx) {
		List<Entry> entries = new ArrayList<>();
		for (ResolvedFeature rf : ctx.resolved().active()) {
			FeatureType t = ctx.featureType(rf.placed().feature().type()).orElse(null);
			if (t != null && t.plot() != null && rf.plot().isPresent()) {
				entries.add(new Entry(rf, t, rf.plot().get()));
			}
		}
		entries.sort(Comparator.<Entry>comparingInt(e -> -e.type().priority()).thenComparing(e -> e.feature().placed().feature().id()));
		ShapeContextImpl shape = new ShapeContextImpl(ctx);
		for (Entry e : entries) {
			String id = e.feature().placed().feature().id();
			shape.begin(id);
			try {
				flatten(shape, ctx, id, e.type().plot(), e.plot());
				shape.commit();
			} catch (RuntimeException ex) {
				shape.discard();
				ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, id, e.type().id().namespace(),
						LocalizedText.of("shape.failed", e.type().id().toString(), id, String.valueOf(ex.getMessage()))));
			}
		}
	}

	private static void flatten(ShapeContextImpl ctx, StageContext stage, String id, PlotSpec spec, Plot p) {
		double r = p.radius();
		double bank = Plots.bank(r);
		int level = Plots.level(ctx::groundHeight, p.x(), p.z(), r);
		double change = Plots.deviation(ctx::groundHeight, p.x(), p.z(), r, level);
		if (change > spec.maxTerrainChange() + 0.5) {
			stage.messages().add(Message.warning(id, "plannedworld:base",
					LocalizedText.of("plot.terrain_change", id, Long.toString(Math.round(change)), Long.toString(Math.round(spec.maxTerrainChange())))));
		}
		double outer = r + bank;
		int x0 = (int) Math.floor(p.x() - outer);
		int x1 = (int) Math.floor(p.x() + outer);
		int z0 = (int) Math.floor(p.z() - outer);
		int z1 = (int) Math.floor(p.z() + outer);
		for (int z = z0; z <= z1; z++) {
			double dz = z + 0.5 - p.z();
			for (int x = x0; x <= x1; x++) {
				double dx = x + 0.5 - p.x();
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > outer) {
					continue;
				}
				double w = 1;
				if (d > r) {
					double t = (d - r) / bank;
					w = 1 - t * t * (3 - 2 * t);
				}
				if (w < 0.02) {
					continue;
				}
				ctx.contribute(x, z, Contribution.replace(level, w, 1.0));
				if (spec.surfaceBlock() != 0 && d <= r * 0.85) {
					ctx.setSurface(x, z, spec.surfaceBlock());
				}
			}
		}
	}
}
