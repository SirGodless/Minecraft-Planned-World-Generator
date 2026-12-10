package io.github.sirgodless.plannedworld.core.plots;

import io.github.sirgodless.plannedworld.api.model.Geometry.PointGeom;
import io.github.sirgodless.plannedworld.api.model.PlotShape;
import java.util.ArrayList;
import java.util.List;

/**
 * Grows the outline of a blob from its definition (origin, speed, seed, target area) in an environment (design doc,
 * section 39). The blob spreads along rays from the origin; every ray has its own speed (from the seed, around the speed of
 * the blob) and stops at the first place that is not free. The front moves until the area has reached the target or no ray
 * can move any further. The outline connects the ends of the rays in order, so it is always a simple polygon. The same
 * definition in the same environment gives the same outline; a blob that is moved grows anew and so adapts to its new
 * surroundings.
 */
final class BlobGrowth {

	/** Where a plot may be: eligible for its type, and not too near to other plots. */
	interface Free {
		boolean test(double x, double z);
	}

	/** Final check of an outline (for example that it keeps clear of other plots between the rays). */
	interface Fit {
		boolean test(List<PointGeom> ring);
	}

	static final int RAYS = 32;
	/** A blob smaller than this share of its target area is not a plot. */
	static final double MIN_SHARE = 0.4;
	/** The reach of a ray is limited to this many radii of a circle with the target area. */
	private static final double MAX_REACH = 3;

	private BlobGrowth() {
	}

	/** The outline, or {@code null} if the origin is not free or the blob stays smaller than {@link #MIN_SHARE} of its target. */
	static List<PointGeom> grow(PlotShape.Blob blob, double step, Free free) {
		return grow(blob, step, free, ring -> true);
	}

	/**
	 * Like {@link #grow(PlotShape.Blob, double, Free)}. An outline that does not pass {@code fit} is drawn in towards the origin
	 * (to 90, 80, ... percent) until it does.
	 */
	static List<PointGeom> grow(PlotShape.Blob blob, double step, Free free, Fit fit) {
		if (!free.test(blob.x(), blob.z())) {
			return null;
		}
		double base = StrictMath.sqrt(blob.size() / StrictMath.PI);
		double maxReach = base * MAX_REACH;
		double[] speed = new double[RAYS];
		double[] reach = new double[RAYS];
		for (int i = 0; i < RAYS; i++) {
			double angle = 2 * StrictMath.PI * i / RAYS;
			double dx = StrictMath.cos(angle);
			double dz = StrictMath.sin(angle);
			double r = 0;
			while (r + step <= maxReach && free.test(blob.x() + dx * (r + step), blob.z() + dz * (r + step))) {
				r += step;
			}
			reach[i] = r;
			// 0.5 to 1.5 times the speed of the blob, from the seed
			speed[i] = blob.speed() * (0.5 + unit(blob.seed(), i));
		}
		// A narrow gap next to a long ray would make a spike: the reach of a ray is limited by its neighbours, which the
		// samples between the rays do not see.
		double[] limited = new double[RAYS];
		for (int i = 0; i < RAYS; i++) {
			limited[i] = Math.min(reach[i], Math.min(reach[(i + 1) % RAYS], reach[(i + RAYS - 1) % RAYS]) * 1.5 + step);
		}
		double[] radius = new double[RAYS];
		if (area(limited) < blob.size()) {
			System.arraycopy(limited, 0, radius, 0, RAYS);
		} else {
			// Time t of the front: the radius of a ray is t times its speed, but not more than its reach. Bisection on t.
			double lo = 0;
			double hi = maxReach / (blob.speed() * 0.5);
			for (int it = 0; it < 60; it++) {
				double mid = (lo + hi) / 2;
				if (area(radii(mid, speed, limited)) < blob.size()) {
					lo = mid;
				} else {
					hi = mid;
				}
			}
			radius = radii(hi, speed, limited);
		}
		for (int shrink = 0; shrink < 6; shrink++) {
			double scale = 1 - 0.1 * shrink;
			double[] scaled = new double[RAYS];
			for (int i = 0; i < RAYS; i++) {
				scaled[i] = radius[i] * scale;
			}
			if (area(scaled) < blob.size() * MIN_SHARE) {
				return null;
			}
			List<PointGeom> ring = new ArrayList<>(RAYS);
			for (int i = 0; i < RAYS; i++) {
				double angle = 2 * StrictMath.PI * i / RAYS;
				double r = Math.max(scaled[i], 0.5);
				ring.add(new PointGeom(blob.x() + r * StrictMath.cos(angle), blob.z() + r * StrictMath.sin(angle)));
			}
			if (fit.test(ring)) {
				return ring;
			}
		}
		return null;
	}

	private static double[] radii(double t, double[] speed, double[] limit) {
		double[] r = new double[RAYS];
		for (int i = 0; i < RAYS; i++) {
			r[i] = Math.min(limit[i], t * speed[i]);
		}
		return r;
	}

	/** Area of the star shaped outline from the radii of the rays. */
	static double area(double[] radius) {
		double s = StrictMath.sin(2 * StrictMath.PI / RAYS);
		double sum = 0;
		for (int i = 0; i < RAYS; i++) {
			sum += radius[i] * radius[(i + 1) % RAYS];
		}
		return 0.5 * s * sum;
	}

	/** Deterministic number in [0, 1) from the seed and the index of the ray. */
	private static double unit(long seed, int i) {
		long h = io.github.sirgodless.plannedworld.api.math.Mix.mix(seed * 0x9E3779B97F4A7C15L + i + 1);
		return (h >>> 11) * 0x1.0p-53;
	}
}
