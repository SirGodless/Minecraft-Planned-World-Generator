package io.github.sirgodless.plannedworld.base.continent;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.base.BaseFeatures;
import io.github.sirgodless.plannedworld.base.grid.MaskOutline;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Random mode for continents (terrain redesign, section 11, milestone 8b): growing blobs on a fixed coarse grid give the land
 * mask ({@link ContinentLayout}); its contours become the polygons of the continents ({@link MaskOutline}).
 *
 * <p>Runs in phase 0, before everything that needs land. It makes nothing if the document has a continent of its own
 * (hand-placed continents replace the generated ones) or blocks the type.
 */
public final class ContinentGenerator implements FeatureGenerator {

	static final Id ID = new Id("plannedworld", "continents");
	/** Cells per side of the layout grid, the same for every world size (spike 2: the shape does not depend on it). */
	static final int GRID = 512;
	/** Attempts of the contour per continent: detail and tolerance in cells; the first that is a valid ring is used. */
	static final double[][] LADDER = {{0.35, 0.2}, {0, 0.2}, {0, 0.1}, {0, 0.03}};

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public int phase() {
		return Tiers.phaseOf(Tiers.CONTINENT);
	}

	@Override
	public Set<Id> produces() {
		return Set.of(BaseFeatures.CONTINENT);
	}

	@Override
	public List<Feature> generate(GeneratorContext ctx) {
		if (ctx.blocked(BaseFeatures.CONTINENT) || !ctx.features().byType(BaseFeatures.CONTINENT).isEmpty()) {
			return List.of();
		}
		long size = ctx.worldSize();
		ContinentLayout.Params params = ContinentLayout.Params.defaults(size);
		ContinentLayout.Result layout = ContinentLayout.generate(GRID, ctx.random("layout"), params);
		if (!layout.reached()) {
			ctx.messages().add(Message.warning("", ctx.generatorId(), LocalizedText.of("generation.land_share_not_reached",
					Long.toString(Math.round(layout.share() * 100)), Long.toString(Math.round(params.minLandShare() * 100)))));
		}
		double cell = (double) size / GRID;
		List<MaskOutline.Ring> rings = new ArrayList<>();
		for (MaskOutline.Ring raw : trace(layout, size)) {
			MaskOutline.Ring ring = MaskOutline.validRing(raw, cell, layout.noiseSeed(), LADDER);
			if (ring == null) {
				ctx.messages().add(Message.warning("", ctx.generatorId(), LocalizedText.of("generation.continent_dropped")));
			} else {
				rings.add(ring);
			}
		}
		// Largest first; equal areas by the first vertex, so that the order never depends on the trace
		rings.sort(Comparator.<MaskOutline.Ring>comparingDouble(r -> -r.area()).thenComparingDouble(r -> r.z()[0]).thenComparingDouble(r -> r.x()[0]));
		List<Feature> out = new ArrayList<>();
		for (int i = 0; i < rings.size(); i++) {
			MaskOutline.Ring ring = rings.get(i);
			out.add(Feature.create("continent_" + String.format("%02d", i + 1), BaseFeatures.CONTINENT, ring.toPolygon())
					.withOrigin(Feature.Origin.generated(ID.toString())));
		}
		return out;
	}

	/** Raw contour loops of the land of a layout (inside on the left), one per piece of land. */
	static List<MaskOutline.Ring> trace(ContinentLayout.Result r, long worldSize) {
		return MaskOutline.trace(r.n(), r.land(), -worldSize / 2.0, -worldSize / 2.0, (double) worldSize / r.n());
	}
}
