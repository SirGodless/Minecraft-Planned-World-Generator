package io.github.sirgodless.plannedworld.api.model;

/**
 * What makes a feature type a plot type (design doc, section 39). A plot type is a polygon feature type: the types that
 * may offer it are the {@code attachesTo} entries of the type (with binding {@code BOUND}), and the queries that decide where a plot
 * may exist are the conditions of the type. Here is the rest: the shape and the size that the plot generator gives a new
 * plot and the limits. {@code countMin}/{@code countMax} and {@code coverMin}/{@code coverMax} are limits per parent: the
 * number of plots, and the share of the area where all queries hold that the plots may cover (0 to 1). {@code gap} is the
 * minimum distance between two plots (0 is dense), {@code fill} the probability that a plot that fits is created at all.
 * {@code bias} says where in the parent the plots go: anywhere (random), or as close to the anchor of the parent as possible
 * ({@code INNER}, first the anchor itself), or as far from it as possible ({@code OUTER}).
 */
public record PlotRules(
		Kind shape,
		double areaMin,
		double areaMax,
		double aspect,
		double speed,
		int countMin,
		int countMax,
		double coverMin,
		double coverMax,
		double gap,
		double fill,
		Bias bias) {

	/** Where in the parent plots are placed. */
	public enum Bias { ANY, INNER, OUTER }

	/** Circle and rectangle are cut out of the area, the blob grows in it. */
	public enum Kind { CIRCLE, RECT, BLOB }

	/** No upper limit of the number of plots. */
	public static final int UNLIMITED = Integer.MAX_VALUE;

	public PlotRules {
		if (shape == null) {
			throw new IllegalArgumentException("Plot rules without a shape");
		}
		if (!(areaMin > 0) || !(areaMax >= areaMin) || !Double.isFinite(areaMax)) {
			throw new IllegalArgumentException("Plot area: 0 < min <= max required");
		}
		if (!(aspect > 0) || !Double.isFinite(aspect) || !(speed > 0) || !Double.isFinite(speed)) {
			throw new IllegalArgumentException("Plot aspect and speed have to be positive");
		}
		if (countMin < 0 || countMax < countMin) {
			throw new IllegalArgumentException("Plot count: 0 <= min <= max required");
		}
		if (!(coverMin >= 0) || !(coverMax >= coverMin) || coverMax > 1) {
			throw new IllegalArgumentException("Plot cover: 0 <= min <= max <= 1 required");
		}
		if (!(gap >= 0) || !Double.isFinite(gap)) {
			throw new IllegalArgumentException("Plot gap must not be negative");
		}
		if (!(fill >= 0) || fill > 1) {
			throw new IllegalArgumentException("Plot fill probability must be between 0 and 1");
		}
		if (bias == null) {
			throw new IllegalArgumentException("Plot rules without a bias");
		}
	}

	public static Builder builder(Kind shape, double areaMin, double areaMax) {
		return new Builder(shape, areaMin, areaMax);
	}

	public static final class Builder {
		private final Kind shape;
		private final double areaMin;
		private final double areaMax;
		private double aspect = 1.5;
		private double speed = 1;
		private int countMin;
		private int countMax = UNLIMITED;
		private double coverMin;
		private double coverMax = 1;
		private double gap;
		private double fill = 1;
		private Bias bias = Bias.ANY;

		private Builder(Kind shape, double areaMin, double areaMax) {
			this.shape = shape;
			this.areaMin = areaMin;
			this.areaMax = areaMax;
		}

		/** Length to width ratio of a rectangle (default 1.5). */
		public Builder aspect(double a) {
			this.aspect = a;
			return this;
		}

		/** Growth speed of a blob (default 1). */
		public Builder speed(double s) {
			this.speed = s;
			return this;
		}

		public Builder count(int min, int max) {
			this.countMin = min;
			this.countMax = max;
			return this;
		}

		public Builder cover(double min, double max) {
			this.coverMin = min;
			this.coverMax = max;
			return this;
		}

		public Builder gap(double g) {
			this.gap = g;
			return this;
		}

		public Builder fill(double f) {
			this.fill = f;
			return this;
		}

		/** Where the plots go in the parent (default anywhere). */
		public Builder bias(Bias b) {
			this.bias = b;
			return this;
		}

		public PlotRules build() {
			return new PlotRules(shape, areaMin, areaMax, aspect, speed, countMin, countMax, coverMin, coverMax, gap, fill, bias);
		}
	}
}
