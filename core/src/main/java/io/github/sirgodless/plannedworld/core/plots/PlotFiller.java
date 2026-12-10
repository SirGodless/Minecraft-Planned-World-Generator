package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Puts features into the plots of the parents of one tier (design doc, section 39, points 6 and 7). Runs right after the
 * {@link PlotGenerator} of the tier, so it sees its plots, hand-placed plots and everything the earlier phases made.
 *
 * <p>Per plot: a plot that already has a child (hand-placed or from another generator) is left alone. Otherwise the types that
 * fit into the plot ({@code fitsPlot}) apply with their conditions, evaluated at the plot, and weights; the order is fixed
 * (priority, then ID). One is drawn by weight. If it consumes the plot, the plot is full. Otherwise the plot stays open for the remaining candidates, each type at most once.
 *
 * <p>A point feature stands in the middle of its plot, a polygon feature takes the outline of the plot. Lines do not fit into
 * plots.
 */
public final class PlotFiller implements FeatureGenerator {

	private final int tier;
	private final Set<Id> produces;

	/**
	 * @param tier  tier of the parents of the plots that this generator serves
	 * @param types all registered types
	 */
	public PlotFiller(int tier, List<FeatureType> types) {
		this.tier = tier;
		TreeSet<Id> produced = new TreeSet<>();
		for (FeatureType plot : types) {
			if (plot.isPlotType() && types.stream().anyMatch(p -> p.tier() == tier && p.accepts(plot))) {
				for (FeatureType filler : types) {
					if (filler.fitsPlot().contains(plot.id().toString()) && filler.geometry() != FeatureType.GeometryKind.POLYLINE) {
						produced.add(filler.id());
					}
				}
			}
		}
		this.produces = Set.copyOf(produced);
	}

	/** Fillers exist for every tier whose plots can take features. */
	public static List<FeatureGenerator> forTypes(List<FeatureType> types) {
		List<FeatureGenerator> out = new ArrayList<>();
		for (int tier = 1; tier <= Tiers.MAX; tier++) {
			PlotFiller g = new PlotFiller(tier, types);
			if (!g.produces().isEmpty()) {
				out.add(g);
			}
		}
		return out;
	}

	@Override
	public Id id() {
		return new Id("plannedworld", "plots_tier" + tier + "_fill");
	}

	/** Same phase as the plots of the tier; the ID makes it run after the {@link PlotGenerator}. */
	@Override
	public int phase() {
		return tier;
	}

	@Override
	public Set<Id> produces() {
		return produces;
	}

	@Override
	public List<Feature> generate(GeneratorContext ctx) {
		List<FeatureType> fillers = new ArrayList<>();
		for (FeatureType t : ctx.featureTypes()) {
			if (produces.contains(t.id()) && !ctx.blocked(t.id())) {
				fillers.add(t);
			}
		}
		fillers.sort(Comparator.comparingInt(FeatureType::priority).thenComparing(t -> t.id().toString()));
		Set<String> occupied = new TreeSet<>();
		for (PlacedFeature p : ctx.features().all()) {
			if (p.parentId() != null) {
				occupied.add(p.parentId());
			}
		}
		List<PlacedFeature> plots = new ArrayList<>();
		for (PlacedFeature p : ctx.features().all()) {
			FeatureType type = ctx.featureType(p.feature().type()).orElse(null);
			if (type != null && type.isPlotType() && p.geometry() instanceof Geometry.Polygon && !occupied.contains(p.feature().id())
					&& tierOfParent(ctx, p) == tier) {
				plots.add(p);
			}
		}
		plots.sort(Comparator.comparing(p -> p.feature().id()));
		List<Feature> created = new ArrayList<>();
		for (PlacedFeature plot : plots) {
			fill(ctx, plot, ctx.featureType(plot.feature().type()).orElseThrow(), fillers, created);
		}
		return created;
	}

	private static int tierOfParent(GeneratorContext ctx, PlacedFeature plot) {
		if (plot.parentId() == null) {
			return -1;
		}
		return ctx.features().byId(plot.parentId()).flatMap(p -> ctx.featureType(p.feature().type())).map(FeatureType::tier).orElse(-1);
	}

	private void fill(GeneratorContext ctx, PlacedFeature plot, FeatureType plotType, List<FeatureType> fillers, List<Feature> out) {
		String plotId = plot.feature().id();
		Rng rng = ctx.random("fill:" + plotId);
		Geometry.Polygon polygon = (Geometry.Polygon) plot.geometry();
		double[] middle = interiorPoint(polygon);
		List<Candidate> open = new ArrayList<>();
		for (FeatureType t : fillers) {
			if (t.fitsPlot().contains(plotType.id().toString())) {
				Candidate c = candidate(ctx, plot, polygon, middle, t);
				if (c != null) {
					open.add(c);
				}
			}
		}
		while (!open.isEmpty()) {
			double total = 0;
			for (Candidate c : open) {
				total += c.weight;
			}
			if (total <= 0) {
				return;
			}
			double roll = rng.nextDouble() * total;
			Candidate pick = open.get(open.size() - 1);
			double acc = 0;
			for (Candidate c : open) {
				acc += c.weight;
				if (roll < acc) {
					pick = c;
					break;
				}
			}
			out.add(pick.feature);
			if (pick.type.consumesPlot()) {
				return;
			}
			open.remove(pick);
		}
	}

	private record Candidate(FeatureType type, Feature feature, double weight) {
	}

	/** The candidate of a type in the plot, or {@code null} if its conditions do not hold there or it has no weight. */
	private Candidate candidate(GeneratorContext ctx, PlacedFeature plot, Geometry.Polygon polygon, double[] middle, FeatureType type) {
		String plotId = plot.feature().id();
		String id = plotId + "/" + type.id().name();
		if (ctx.features().byId(id).isPresent()) {
			return null;
		}
		Geometry inside;
		Geometry evaluated;
		if (type.geometry() == FeatureType.GeometryKind.POLYGON) {
			inside = polygon;
			evaluated = polygon;
		} else {
			// A point of a child lies relative to the anchor of its parent; the conditions see it in world coordinates
			inside = new Geometry.PointGeom(middle[0] - plot.geometry().anchorX(), middle[1] - plot.geometry().anchorZ());
			evaluated = new Geometry.PointGeom(middle[0], middle[1]);
		}
		ConditionResult result = ctx.evaluate(Feature.create(id, type.id(), evaluated));
		if (!result.ok() || result.weight() <= 0) {
			return null;
		}
		Feature feature = Feature.create(id, type.id(), inside).withOrigin(Feature.Origin.generated(ctx.generatorId()))
				.withRelations(List.of(new Feature.Relation(FeatureGenerator.PARENT_ROLE, plot.feature().id())));
		return new Candidate(type, feature, result.weight());
	}

	/** A point inside the plot: the origin of its shape if it lies inside, otherwise the middle of the bounds or a scan for one. */
	static double[] interiorPoint(Geometry.Polygon polygon) {
		if (polygon.shape() != null && GeometryMath.contains(polygon, polygon.shape().anchorX(), polygon.shape().anchorZ())) {
			return new double[] { polygon.shape().anchorX(), polygon.shape().anchorZ() };
		}
		Box b = polygon.bounds();
		double cx = (b.minX() + b.maxX()) / 2;
		double cz = (b.minZ() + b.maxZ()) / 2;
		if (GeometryMath.contains(polygon, cx, cz)) {
			return new double[] { cx, cz };
		}
		int n = 24;
		double best = Double.MAX_VALUE;
		double[] found = { polygon.anchorX(), polygon.anchorZ() };
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				double x = b.minX() + (i + 0.5) / n * (b.maxX() - b.minX());
				double z = b.minZ() + (j + 0.5) / n * (b.maxZ() - b.minZ());
				double d = Math.hypot(x - cx, z - cz);
				if (d < best && GeometryMath.contains(polygon, x, z)) {
					best = d;
					found = new double[] { x, z };
				}
			}
		}
		return found;
	}
}
