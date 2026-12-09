package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Feature;
import io.github.sirgodless.plannedworld.api.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.GeneratorContext;
import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.GeometryMath;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.Tiers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Random mode for continents (terrain redesign, section 11, milestone 8b): growing blobs on a fixed coarse grid give the land
 * mask ({@link ContinentLayout}); its contours become the polygons of the continents ({@link ContinentOutline}).
 *
 * <p>Runs in phase 0, before everything that needs land. It makes nothing if the document has a continent of its own
 * (hand-placed continents replace the generated ones) or blocks the type.
 */
final class ContinentGenerator implements FeatureGenerator {

	static final Id ID = new Id("plannedworld", "continents");
	/** Cells per side of the layout grid, the same for every world size (spike 2: the shape does not depend on it). */
	static final int GRID = 512;
	/** Attempts of the contour per continent: detail and tolerance in cells; the first that is a valid ring is used. */
	private static final double[][] LADDER = {{0.35, 0.2}, {0, 0.2}, {0, 0.1}, {0, 0.03}};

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
		List<ContinentOutline.Ring> rings = new ArrayList<>();
		for (ContinentOutline.Ring raw : ContinentOutline.trace(layout, size)) {
			ContinentOutline.Ring ring = validRing(raw, cell, layout.noiseSeed());
			if (ring == null) {
				ctx.messages().add(Message.warning("", ctx.generatorId(), LocalizedText.of("generation.continent_dropped")));
			} else {
				rings.add(ring);
			}
		}
		// Largest first; equal areas by the first vertex, so that the order never depends on the trace
		rings.sort(Comparator.<ContinentOutline.Ring>comparingDouble(r -> -r.area()).thenComparingDouble(r -> r.z()[0]).thenComparingDouble(r -> r.x()[0]));
		List<Feature> out = new ArrayList<>();
		for (int i = 0; i < rings.size(); i++) {
			ContinentOutline.Ring ring = rings.get(i);
			List<Geometry.PointGeom> points = new ArrayList<>(ring.size());
			for (int k = 0; k < ring.size(); k++) {
				points.add(new Geometry.PointGeom(ring.x()[k], ring.z()[k]));
			}
			out.add(Feature.create("continent_" + String.format("%02d", i + 1), BaseFeatures.CONTINENT, new Geometry.Polygon(points))
					.withOrigin(Feature.Origin.generated(ID.toString())));
		}
		return out;
	}

	/** The first outline of the ladder that is a ring without self-intersection, otherwise {@code null}. */
	static ContinentOutline.Ring validRing(ContinentOutline.Ring raw, double cell, long noiseSeed) {
		return validRing(raw, cell, noiseSeed, LADDER);
	}

	/** Like {@link #validRing(ContinentOutline.Ring, double, long)} with a ladder of {detail, tolerance} steps of its own. */
	static ContinentOutline.Ring validRing(ContinentOutline.Ring raw, double cell, long noiseSeed, double[][] ladder) {
		for (double[] step : ladder) {
			ContinentOutline.Ring ring = ContinentOutline.finish(raw, cell, noiseSeed, step[0], step[1]);
			if (ring == null) {
				continue;
			}
			List<Geometry.PointGeom> points = new ArrayList<>(ring.size());
			for (int k = 0; k < ring.size(); k++) {
				points.add(new Geometry.PointGeom(ring.x()[k], ring.z()[k]));
			}
			if (!GeometryMath.selfIntersects(new Geometry.Polygon(points))) {
				return ring;
			}
		}
		return null;
	}
}
