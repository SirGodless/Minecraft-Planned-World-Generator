package io.github.sirgodless.plannedworld.api.math;

/** Smooth interpolation curves. */
public final class Smooth {

	private Smooth() {
	}

	/** The cubic curve {@code c * c * (3 - 2 * c)} for {@code c} in [0, 1], without clamping. */
	public static double curve(double c) {
		return c * c * (3 - 2 * c);
	}

	/** Smoothstep: 0 for {@code t <= 0}, 1 for {@code t >= 1}, the cubic curve in between. */
	public static double step(double t) {
		return curve(Math.max(0, Math.min(1, t)));
	}
}
