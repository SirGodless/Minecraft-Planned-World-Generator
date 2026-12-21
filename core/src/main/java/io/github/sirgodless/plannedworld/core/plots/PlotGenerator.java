package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Creates the plots of all plot types for the features of one tier (design doc, section 39). For every parent of the tier
 * and every plot type that the parent accepts, the region where all queries of the type hold is found on a grid and the plots
 * are placed in it ({@link PlotLayout}). The plots become children of the parent (generated, so they can be removed again,
 * and edited by hand: a hand-placed plot of the same parent is kept and counts for the limits). Runs in the phase of the
 * children of the tier, so everything of the tier itself exists and the types below it can be placed into the plots.
 *
 * <p>Parents are polygons (the area itself) and points with an influence radius (a disc).
 */
public final class PlotGenerator implements FeatureGenerator {

	private final int tier;
	private final Set<Id> produces;

	/**
	 * @param tier  tier of the parents that this generator serves
	 * @param types all registered types; the plot types that a parent of the tier accepts are produced
	 */
	public PlotGenerator(int tier, List<FeatureType> types) {
		this.tier = tier;
		TreeSet<Id> produced = new TreeSet<>();
		for (FeatureType plot : types) {
			if (plot.isPlotType() && types.stream().anyMatch(p -> p.tier() == tier && p.accepts(plot))) {
				produced.add(plot.id());
			}
		}
		this.produces = Set.copyOf(produced);
	}

	/** Plot generators exist for every tier that has parents of plot types; the others would produce nothing. */
	public static List<FeatureGenerator> forTypes(List<FeatureType> types) {
		List<FeatureGenerator> out = new ArrayList<>();
		for (int tier = 1; tier <= Tiers.MAX; tier++) {
			PlotGenerator g = new PlotGenerator(tier, types);
			if (!g.produces().isEmpty()) {
				out.add(g);
			}
		}
		return out;
	}

	@Override
	public Id id() {
		return new Id("plannedworld", "plots_tier" + tier);
	}

	/** The children of tier {@code t} are in phase {@code t}, and the plots come in the same phase. */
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
		List<FeatureType> plotTypes = new ArrayList<>();
		for (FeatureType t : ctx.featureTypes()) {
			if (produces.contains(t.id()) && !ctx.blocked(t.id())) {
				plotTypes.add(t);
			}
		}
		// Fixed order: higher priority first (the market gets the middle before the smith), then ID
		plotTypes.sort(java.util.Comparator.comparingInt((FeatureType t) -> -t.priority()).thenComparing(t -> t.id().toString()));
		List<Feature> created = new ArrayList<>();
		// Plots of other types made earlier in this run (not in the index yet) occupy space too
		java.util.Map<String, List<Geometry.Polygon>> madeHere = new java.util.HashMap<>();
		java.util.Map<String, List<PlacedFeature>> byParent = Wishes.byParent(ctx);
		for (PlacedFeature parent : ctx.features().all()) {
			FeatureType parentType = ctx.featureType(parent.feature().type()).orElse(null);
			if (parentType == null || parentType.tier() != tier || ctx.blocked(parentType.id())) {
				continue;
			}
			PlotNeed need = plotNeed(ctx, parent, parentType, plotTypes, byParent);
			for (FeatureType plotType : plotTypes) {
				if (parentType.accepts(plotType)) {
					List<Feature> made = generateFor(ctx, parent, parentType, plotType, madeHere.computeIfAbsent(parent.feature().id(), k -> new ArrayList<>()),
							need, byParent);
					created.addAll(made);
					for (Feature f : made) {
						madeHere.get(parent.feature().id()).add((Geometry.Polygon) f.geometry());
					}
				}
			}
		}
		return created;
	}

	/**
	 * What the wishes of a parent ask of the plot types: the plot types that serve a wish (they are made only as often as the
	 * wishes need, whatever their own count says) and how many plots each needs.
	 */
	private record PlotNeed(java.util.Map<Id, Integer> plots, java.util.Set<Id> driven) {
	}

	private PlotNeed plotNeed(GeneratorContext ctx, PlacedFeature parent, FeatureType parentType, List<FeatureType> plotTypes,
			java.util.Map<String, List<PlacedFeature>> byParent) {
		java.util.Map<Id, Integer> plots = new java.util.HashMap<>();
		java.util.Set<Id> driven = new java.util.HashSet<>();
		for (Wishes.Demand d : Wishes.demands(ctx, parent, parentType, byParent)) {
			boolean assigned = false;
			for (FeatureType target : d.targets()) {
				FeatureType best = null; // plotTypes are sorted: the best plot type that the parent accepts and the target fits into
				for (FeatureType p : plotTypes) {
					if (parentType.accepts(p) && target.fitsPlot().contains(p.id().toString())) {
						driven.add(p.id());
						if (best == null) {
							best = p;
						}
					}
				}
				if (best != null && !assigned && d.shortfall() > 0) {
					plots.merge(best.id(), d.shortfall(), Integer::sum);
					assigned = true;
				}
			}
		}
		return new PlotNeed(plots, driven);
	}

	private List<Feature> generateFor(GeneratorContext ctx, PlacedFeature parent, FeatureType parentType, FeatureType plotType,
			List<Geometry.Polygon> madeHere, PlotNeed need, java.util.Map<String, List<PlacedFeature>> byParent) {
		PlotRules rules = plotType.plotRules();
		Box bounds = searchBox(ctx, parent, parentType);
		if (bounds == null) {
			return List.of();
		}
		List<Geometry.Polygon> existing = new ArrayList<>();
		List<Geometry.Polygon> others = new ArrayList<>();
		int empty = 0;
		for (PlacedFeature p : ctx.features().all()) {
			if (parent.feature().id().equals(p.parentId()) && p.geometry() instanceof Geometry.Polygon poly) {
				FeatureType t = ctx.featureType(p.feature().type()).orElse(null);
				if (t != null && t.isPlotType()) {
					(t.id().equals(plotType.id()) ? existing : others).add(poly);
					if (t.id().equals(plotType.id()) && byParent.getOrDefault(p.feature().id(), List.of()).isEmpty()) {
						empty++;
					}
				}
			}
		}
		if (need.driven().contains(plotType.id())) {
			// The wishes decide how many plots: those that wait empty come first, the rest is made. The wishes warn about a shortfall.
			int wanted = Math.max(0, need.plots().getOrDefault(plotType.id(), 0) - empty);
			if (wanted == 0) {
				return List.of();
			}
			rules = new PlotRules(rules.shape(), rules.areaMin(), rules.areaMax(), rules.aspect(), rules.speed(), 0,
					(int) Math.min(rules.countMax(), (long) existing.size() + wanted), rules.coverMin(), rules.coverMax(), rules.gap(),
					rules.fill(), rules.bias());
		}
		others.addAll(madeHere);
		double cell = PlotRegion.cellSize(bounds, rules.areaMin());
		String parentId = parent.feature().id();
		PlotRegion region = PlotRegion.build(bounds, cell, (x, z) -> inParent(parent, parentType, x, z) && queriesHold(ctx, plotType, x, z));
		Rng rng = ctx.random(parentId + ":" + plotType.id());
		PlotLayout.Result result = PlotLayout.place(region, rules, existing, others, rng, parent.geometry().anchorX(), parent.geometry().anchorZ());
		List<Feature> out = new ArrayList<>();
		int n = existing.size();
		for (Geometry.Polygon plot : result.plots()) {
			String id;
			do {
				n++;
				id = parentId + "/" + plotType.id().name() + "_" + n;
			} while (ctx.features().byId(id).isPresent());
			out.add(Feature.create(id, plotType.id(), plot).withOrigin(Feature.Origin.generated(ctx.generatorId()))
					.withRelations(List.of(new Feature.Relation(FeatureGenerator.PARENT_ROLE, parentId))));
		}
		int total = existing.size() + out.size();
		double region0 = region.area();
		if (total < rules.countMin() || result.covered() < rules.coverMin() * region0) {
			ctx.messages().add(Message.warning(parentId, ctx.generatorId(), LocalizedText.of("plots.too_few", parentId, plotType.id().toString(),
					Integer.toString(total), Integer.toString(rules.countMin()))));
		}
		return out;
	}

	/** The area to search: the bounds of a polygon, a square around a point with an influence radius. */
	private Box searchBox(GeneratorContext ctx, PlacedFeature parent, FeatureType parentType) {
		double half = ctx.worldSize() / 2.0;
		Box b;
		if (parent.geometry() instanceof Geometry.Polygon) {
			b = parent.geometry().bounds();
		} else if (parent.geometry() instanceof Geometry.PointGeom p && parentType.influence(parent.feature()) > 0) {
			double r = parentType.influence(parent.feature());
			b = new Box(p.x() - r, p.z() - r, p.x() + r, p.z() + r);
		} else {
			return null;
		}
		double minX = Math.max(b.minX(), -half);
		double minZ = Math.max(b.minZ(), -half);
		double maxX = Math.min(b.maxX(), half);
		double maxZ = Math.min(b.maxZ(), half);
		return minX < maxX && minZ < maxZ ? new Box(minX, minZ, maxX, maxZ) : null;
	}

	private static boolean inParent(PlacedFeature parent, FeatureType parentType, double x, double z) {
		if (parent.geometry() instanceof Geometry.PointGeom p) {
			double r = parentType.influence(parent.feature());
			return Math.hypot(x - p.x(), z - p.z()) <= r;
		}
		return GeometryMath.contains(parent.geometry(), x, z);
	}

	/** The queries of the plot type at a point: a plot that is a candidate there. */
	private boolean queriesHold(GeneratorContext ctx, FeatureType plotType, double x, double z) {
		Geometry.Polygon probe = new Geometry.Polygon(List.of(new Geometry.PointGeom(x, z), new Geometry.PointGeom(x + 1, z),
				new Geometry.PointGeom(x, z + 1)));
		return ctx.evaluate(Feature.create("plots/probe", plotType.id(), probe)).ok();
	}
}
