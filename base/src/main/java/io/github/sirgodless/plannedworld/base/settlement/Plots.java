package io.github.sirgodless.plannedworld.base.settlement;

import java.util.function.DoubleBinaryOperator;

/** Shared geometry of plots: the level to which a plot is flattened and the width of its transition. */
final class Plots {

	private Plots() {
	}

	/** Points around the circle used to measure the terrain. */
	static final int SAMPLES = 8;

	/** Width of the transition outside the plot. */
	static double bank(double radius) {
		return Math.max(4, 0.6 * radius);
	}

	/** Block height of the flattened plot: the rounded mean of the ground at the center and on the circle. */
	static int level(DoubleBinaryOperator ground, double x, double z, double radius) {
		double sum = ground.applyAsDouble(x, z);
		for (int i = 0; i < SAMPLES; i++) {
			double a = 2 * Math.PI * i / SAMPLES;
			sum += ground.applyAsDouble(x + radius * StrictMath.cos(a), z + radius * StrictMath.sin(a));
		}
		return (int) Math.round(sum / (SAMPLES + 1));
	}

	/** Greatest distance of the ground from the level at the center and on the circle. */
	static double deviation(DoubleBinaryOperator ground, double x, double z, double radius, int level) {
		double d = Math.abs(ground.applyAsDouble(x, z) - level);
		for (int i = 0; i < SAMPLES; i++) {
			double a = 2 * Math.PI * i / SAMPLES;
			d = Math.max(d, Math.abs(ground.applyAsDouble(x + radius * StrictMath.cos(a), z + radius * StrictMath.sin(a)) - level));
		}
		return d;
	}
}
