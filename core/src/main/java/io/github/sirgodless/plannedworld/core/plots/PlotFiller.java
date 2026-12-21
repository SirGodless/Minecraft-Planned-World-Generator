package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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
		Map<String, List<PlacedFeature>> byParent = Wishes.byParent(ctx);
		// The empty plots of the parents of this tier, by parent
		Map<String, List<PlacedFeature>> freeByOwner = new TreeMap<>();
		for (PlacedFeature p : ctx.features().all()) {
			FeatureType type = ctx.featureType(p.feature().type()).orElse(null);
			if (type != null && type.isPlotType() && p.geometry() instanceof Geometry.Polygon
					&& byParent.getOrDefault(p.feature().id(), List.of()).isEmpty() && tierOfParent(ctx, p) == tier) {
				freeByOwner.computeIfAbsent(p.parentId(), k -> new ArrayList<>()).add(p);
			}
		}
		List<Feature> created = new ArrayList<>();
		for (Map.Entry<String, List<PlacedFeature>> e : freeByOwner.entrySet()) {
			PlacedFeature owner = ctx.features().byId(e.getKey()).orElseThrow();
			FeatureType ownerType = ctx.featureType(owner.feature().type()).orElseThrow();
			List<PlacedFeature> free = new ArrayList<>(e.getValue());
			free.sort(Comparator.comparing(p -> p.feature().id()));
			Run run = new Run(ctx, free, fillers);
			for (PlacedFeature d : Wishes.below(byParent, e.getKey())) {
				ctx.featureType(d.feature().type()).ifPresent(run.present::add);
			}
			serveWishes(run, owner, ownerType, byParent);
			// Whatever is still empty is filled by weight
			for (PlacedFeature plot : new ArrayList<>(run.free)) {
				fillByWeight(run, plot);
			}
			created.addAll(run.created);
		}
		return created;
	}

	private static int tierOfParent(GeneratorContext ctx, PlacedFeature plot) {
		if (plot.parentId() == null) {
			return -1;
		}
		return ctx.features().byId(plot.parentId()).flatMap(p -> ctx.featureType(p.feature().type())).map(FeatureType::tier).orElse(-1);
	}

	/** The state of the filling of one parent: its empty plots, what stands in it (for the needs), what this run made. */
	private static final class Run {
		final GeneratorContext ctx;
		final List<PlacedFeature> free;
		final List<FeatureType> fillers;
		final List<FeatureType> present = new ArrayList<>();
		final List<Feature> created = new ArrayList<>();
		final Set<String> usedIds = new TreeSet<>();

		Run(GeneratorContext ctx, List<PlacedFeature> free, List<FeatureType> fillers) {
			this.ctx = ctx;
			this.free = free;
			this.fillers = fillers;
		}

		/** A type can only be built if everything that it needs is there (or was made before it in this run). */
		boolean needsMet(FeatureType t) {
			for (NeedSpec n : t.needs()) {
				if (present.stream().noneMatch(n::matches)) {
					return false;
				}
			}
			return true;
		}

		void add(Candidate c) {
			created.add(c.feature);
			usedIds.add(c.feature.id());
			present.add(c.type);
			if (c.type.consumesPlot()) {
				free.remove(c.plot);
			}
		}
	}

	/**
	 * The wishes of the parent in their order (required first, then by the priority of the best target): for every missing
	 * feature all pairs of a target type and a free plot that fit are looked at, and one is drawn by weight. A wish that cannot
	 * be met up to its minimum is a warning, not an error.
	 */
	private void serveWishes(Run run, PlacedFeature owner, FeatureType ownerType, Map<String, List<PlacedFeature>> byParent) {
		GeneratorContext ctx = run.ctx;
		for (Wishes.Demand d : Wishes.demands(ctx, owner, ownerType, byParent)) {
			Rng rng = ctx.random("wish:" + owner.feature().id() + ":" + d.want().target());
			int placed = 0;
			while (placed < d.shortfall()) {
				List<Candidate> options = new ArrayList<>();
				for (FeatureType t : d.targets()) {
					if (!produces.contains(t.id()) || !run.needsMet(t)) {
						continue;
					}
					for (PlacedFeature plot : run.free) {
						Candidate c = candidate(run, plot, t);
						if (c != null) {
							options.add(c);
						}
					}
				}
				if (options.isEmpty()) {
					break;
				}
				run.add(draw(options, rng));
				placed++;
			}
			if (d.target() > 0 && d.existing() + placed < d.want().min()) {
				ctx.messages().add(Message.warning(owner.feature().id(), ctx.generatorId(), LocalizedText.of("wants.unmet",
						owner.feature().id(), d.want().target(), Integer.toString(d.existing() + placed), Integer.toString(d.want().min()))));
			}
		}
	}

	/** Fills a plot with what fits, drawn by weight; ends when the plot is used up or nothing fits any more. */
	private void fillByWeight(Run run, PlacedFeature plot) {
		FeatureType plotType = run.ctx.featureType(plot.feature().type()).orElseThrow();
		Rng rng = run.ctx.random("fill:" + plot.feature().id());
		while (run.free.contains(plot)) {
			List<Candidate> open = new ArrayList<>();
			for (FeatureType t : run.fillers) {
				if (t.fitsPlot().contains(plotType.id().toString()) && run.needsMet(t)) {
					Candidate c = candidate(run, plot, t);
					if (c != null) {
						open.add(c);
					}
				}
			}
			if (open.isEmpty()) {
				return;
			}
			// A type that does not use the plot up can only be there once: its ID is taken, so the next round does not offer it again
			run.add(draw(open, rng));
		}
	}

	private static Candidate draw(List<Candidate> options, Rng rng) {
		double total = 0;
		for (Candidate c : options) {
			total += c.weight;
		}
		double roll = rng.nextDouble() * total;
		double acc = 0;
		for (Candidate c : options) {
			acc += c.weight;
			if (roll < acc) {
				return c;
			}
		}
		return options.get(options.size() - 1);
	}

	private record Candidate(FeatureType type, Feature feature, double weight, PlacedFeature plot) {
	}

	/** The candidate of a type in the plot, or {@code null} if it is taken, its conditions do not hold there or it has no weight. */
	private Candidate candidate(Run run, PlacedFeature plot, FeatureType type) {
		GeneratorContext ctx = run.ctx;
		FeatureType plotType = ctx.featureType(plot.feature().type()).orElseThrow();
		if (!type.fitsPlot().contains(plotType.id().toString())) {
			return null;
		}
		Geometry.Polygon polygon = (Geometry.Polygon) plot.geometry();
		double[] middle = interiorPoint(polygon);
		String id = plot.feature().id() + "/" + type.id().name();
		if (ctx.features().byId(id).isPresent() || run.usedIds.contains(id)) {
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
		return new Candidate(type, feature, result.weight(), plot);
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
