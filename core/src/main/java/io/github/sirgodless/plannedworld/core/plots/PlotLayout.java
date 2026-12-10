package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.Geometry.PointGeom;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import java.util.ArrayList;
import java.util.List;

/**
 * Places plots of one type in a parent (design doc, section 39): picks free places inside the region where the queries of the
 * plot type hold, gives them a shape and a size from the rules, and stops at the limits (number, share of the region,
 * distance, fill probability). Plots of one parent never overlap and keep the gap to each other. Pure computation on a
 * region, the occupied space and a random stream, so it can be tested without a plan.
 */
final class PlotLayout {

	/** Tries to find a free place for one plot before it gives up. */
	private static final int PLACE_TRIES = 40;
	/** Attempts to shrink a plot that does not fit. */
	private static final int SHRINK_TRIES = 3;
	/** Plots that could not be placed in a row before the type is done in this parent. */
	private static final int MAX_FAILURES = 8;

	/** Result: the new plots and how much of the region the plots of the type cover in total. */
	record Result(List<Geometry.Polygon> plots, double covered) {
	}

	private PlotLayout() {
	}

	/**
	 * @param existing plots of this type that are already there (they count for the limits)
	 * @param others   other occupied space in the parent (plots of other types)
	 * @param anchorX  anchor of the parent, the reference of {@link PlotRules.Bias}
	 */
	static Result place(PlotRegion region, PlotRules rules, List<Geometry.Polygon> existing, List<Geometry.Polygon> others, Rng rng,
			double anchorX, double anchorZ) {
		List<Geometry.Polygon> occupied = new ArrayList<>(existing);
		occupied.addAll(others);
		List<Geometry.Polygon> created = new ArrayList<>();
		double covered = 0;
		for (Geometry.Polygon p : existing) {
			covered += area(p.ring());
		}
		double maxCover = rules.coverMax() * region.area();
		int count = existing.size();
		int failures = 0;
		int rounds = 0;
		// With a bias the candidates come in a fixed order, each once; without, they are drawn
		java.util.Iterator<double[]> ordered = rules.bias() == PlotRules.Bias.ANY || region.isEmpty() ? null
				: region.byDistance(anchorX, anchorZ, rules.bias() == PlotRules.Bias.INNER).iterator();
		// The fill probability decides for every plot that would fit: a skipped plot still counts as a round, so the loop ends
		while (!region.isEmpty() && count < rules.countMax() && covered < maxCover && failures < MAX_FAILURES && rounds++ < 400) {
			double[] at = ordered == null ? freePoint(region, rules.gap(), occupied, rng) : nextFree(ordered, rules.gap() + Math.sqrt(rules.areaMin() / Math.PI), occupied);
			if (at == null) {
				failures++;
				continue;
			}
			double area = rules.areaMin() + (rules.areaMax() - rules.areaMin()) * rng.nextDouble();
			double fillRoll = rng.nextDouble();
			double rotation = rng.nextDouble() * 180;
			long blobSeed = rng.nextLong();
			if (fillRoll >= rules.fill()) {
				continue;
			}
			if (covered + area > maxCover) {
				area = maxCover - covered;
				if (area < rules.areaMin() * 0.5) {
					break;
				}
			}
			Geometry.Polygon plot = null;
			for (int attempt = 0; attempt < SHRINK_TRIES && plot == null; attempt++) {
				plot = shape(region, rules, at[0], at[1], area, rotation, blobSeed, occupied);
				area *= 0.7;
			}
			if (plot == null) {
				failures++;
				continue;
			}
			failures = 0;
			created.add(plot);
			occupied.add(plot);
			covered += area(plot.ring());
			count++;
		}
		return new Result(List.copyOf(created), covered);
	}

	/** The next candidate that keeps {@code clearance} from the occupied plots: the gap plus the radius of the smallest plot. */
	private static double[] nextFree(java.util.Iterator<double[]> ordered, double clearance, List<Geometry.Polygon> occupied) {
		while (ordered.hasNext()) {
			double[] p = ordered.next();
			if (!near(p[0], p[1], clearance, occupied)) {
				return p;
			}
		}
		return null;
	}

	private static double[] freePoint(PlotRegion region, double gap, List<Geometry.Polygon> occupied, Rng rng) {
		for (int i = 0; i < PLACE_TRIES; i++) {
			double[] p = region.randomPoint(rng);
			if (!near(p[0], p[1], gap, occupied)) {
				return p;
			}
		}
		return null;
	}

	/** Whether the point is inside an occupied plot or closer than the gap to one. */
	static boolean near(double x, double z, double gap, List<Geometry.Polygon> occupied) {
		for (Geometry.Polygon o : occupied) {
			if (GeometryMath.contains(o, x, z)) {
				return true;
			}
			if (gap > 0 && distance(x, z, o) < gap) {
				return true;
			}
		}
		return false;
	}

	private static double distance(double x, double z, Geometry.Polygon p) {
		double best = Double.MAX_VALUE;
		List<PointGeom> r = p.ring();
		for (int i = 0; i < r.size(); i++) {
			PointGeom a = r.get(i);
			PointGeom b = r.get((i + 1) % r.size());
			best = Math.min(best, GeometryMath.nearestOnSegment(x, z, a.x(), a.z(), b.x(), b.z()).distance());
		}
		return best;
	}

	private static Geometry.Polygon shape(PlotRegion region, PlotRules rules, double x, double z, double area, double rotation, long seed,
			List<Geometry.Polygon> occupied) {
		PlotShape shape;
		switch (rules.shape()) {
			case CIRCLE -> shape = new PlotShape.Circle(x, z, StrictMath.sqrt(area / StrictMath.PI));
			case RECT -> {
				double width = StrictMath.sqrt(area * rules.aspect());
				shape = new PlotShape.Rect(x, z, width, area / width, rotation);
			}
			default -> {
				PlotShape.Blob blob = new PlotShape.Blob(x, z, rules.speed(), seed, area);
				List<PointGeom> ring = BlobGrowth.grow(blob, region.cell() / 2, (px, pz) -> region.at(px, pz) && !near(px, pz, rules.gap(), occupied),
						r -> apart(new Geometry.Polygon(r), rules.gap(), occupied));
				return ring == null ? null : new Geometry.Polygon(ring, blob);
			}
		}
		Geometry.Polygon polygon = Geometry.Polygon.of(shape);
		return fits(region, polygon, rules.gap(), occupied) ? polygon : null;
	}

	/** A cut shape fits if it lies in the region (corners, edges and inside, sampled at the cell size) and keeps the gap. */
	private static boolean fits(PlotRegion region, Geometry.Polygon polygon, double gap, List<Geometry.Polygon> occupied) {
		List<PointGeom> ring = polygon.ring();
		double step = region.cell();
		for (int i = 0; i < ring.size(); i++) {
			PointGeom a = ring.get(i);
			PointGeom b = ring.get((i + 1) % ring.size());
			double len = Math.hypot(b.x() - a.x(), b.z() - a.z());
			int n = Math.max(1, (int) Math.ceil(len / step));
			for (int k = 0; k < n; k++) {
				double t = (double) k / n;
				if (!region.at(a.x() + (b.x() - a.x()) * t, a.z() + (b.z() - a.z()) * t)) {
					return false;
				}
			}
		}
		io.github.sirgodless.plannedworld.api.model.Box bounds = polygon.bounds();
		for (double z = bounds.minZ() + step / 2; z < bounds.maxZ(); z += step) {
			for (double x = bounds.minX() + step / 2; x < bounds.maxX(); x += step) {
				if (GeometryMath.contains(polygon, x, z) && !region.at(x, z)) {
					return false;
				}
			}
		}
		return apart(polygon, gap, occupied);
	}

	/** Whether the polygon keeps the gap to all occupied plots (and does not touch or overlap them). */
	private static boolean apart(Geometry.Polygon polygon, double gap, List<Geometry.Polygon> occupied) {
		for (Geometry.Polygon o : occupied) {
			if (GeometryMath.distance(polygon, o) <= Math.max(gap, 1e-6)) {
				return false;
			}
		}
		return true;
	}

	static double area(List<PointGeom> ring) {
		double s = 0;
		for (int i = 0; i < ring.size(); i++) {
			PointGeom a = ring.get(i);
			PointGeom b = ring.get((i + 1) % ring.size());
			s += a.x() * b.z() - b.x() * a.z();
		}
		return Math.abs(s) / 2;
	}
}
