package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.core.util.SplitMixRng;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The wishes of a feature for contents that stand in plots (design doc, section 40.1), as numbers: how many the feature
 * wants, how many it has. Both the plot generator (how many plots) and the filler (what goes in them) read the same
 * numbers, so the draw of the number comes from the seed, the owner and the target only and not from a generator.
 *
 * <p>A wish whose targets are no types that fit into plots is not served here.
 */
final class Wishes {

	private Wishes() {
	}

	/**
	 * One wish with the drawn number of features, what the owner has already, and the types that can serve it (those that fit
	 * into plots, best first: priority, then ID).
	 */
	record Demand(WantSpec want, int target, int existing, List<FeatureType> targets) {

		/** How many are still missing. */
		int shortfall() {
			return Math.max(0, target - existing);
		}
	}

	/** The features by the ID of their parent. */
	static Map<String, List<PlacedFeature>> byParent(GeneratorContext ctx) {
		Map<String, List<PlacedFeature>> out = new HashMap<>();
		for (PlacedFeature p : ctx.features().all()) {
			if (p.parentId() != null) {
				out.computeIfAbsent(p.parentId(), k -> new ArrayList<>()).add(p);
			}
		}
		return out;
	}

	/** All features below a feature, at any depth. */
	static List<PlacedFeature> below(Map<String, List<PlacedFeature>> byParent, String id) {
		List<PlacedFeature> out = new ArrayList<>();
		collect(byParent, id, out);
		return out;
	}

	private static void collect(Map<String, List<PlacedFeature>> byParent, String id, List<PlacedFeature> out) {
		for (PlacedFeature c : byParent.getOrDefault(id, List.of())) {
			out.add(c);
			collect(byParent, c.feature().id(), out);
		}
	}

	/** The wishes of the owner that plots serve, in the fixed order: required first, then the best target by priority, then target. */
	static List<Demand> demands(GeneratorContext ctx, PlacedFeature owner, FeatureType ownerType, Map<String, List<PlacedFeature>> byParent) {
		List<PlacedFeature> descendants = null;
		List<Demand> out = new ArrayList<>();
		for (WantSpec w : ownerType.wantsOf(owner.feature())) {
			List<FeatureType> targets = new ArrayList<>();
			for (FeatureType t : ctx.featureTypes()) {
				if (w.matches(t) && !t.fitsPlot().isEmpty() && !ctx.blocked(t.id())) {
					targets.add(t);
				}
			}
			if (targets.isEmpty()) {
				continue;
			}
			targets.sort(Comparator.comparingInt((FeatureType t) -> -t.priority()).thenComparing(t -> t.id().toString()));
			if (descendants == null) {
				descendants = below(byParent, owner.feature().id());
			}
			int existing = 0;
			for (PlacedFeature d : descendants) {
				FeatureType dt = ctx.featureType(d.feature().type()).orElse(null);
				if (dt != null && w.matches(dt)) {
					existing++;
				}
			}
			out.add(new Demand(w, draw(ctx.seed(), owner.feature().id(), w), existing, List.copyOf(targets)));
		}
		out.sort(Comparator.comparing((Demand d) -> !d.want().required())
				.thenComparingInt(d -> -d.targets().get(0).priority())
				.thenComparing(d -> d.want().target()));
		return out;
	}

	/** The number the owner wants: nothing if the chance does not hold (a required wish has no chance), otherwise between min and max. */
	static int draw(long seed, String ownerId, WantSpec w) {
		Rng rng = SplitMixRng.forStage(seed, "wants:" + ownerId + ":" + w.target());
		double roll = rng.nextDouble();
		if (!w.required() && roll >= w.chance()) {
			return 0;
		}
		if (w.max() == WantSpec.UNLIMITED || w.max() == w.min()) {
			return w.min();
		}
		return w.min() + rng.nextInt(w.max() - w.min() + 1);
	}
}
