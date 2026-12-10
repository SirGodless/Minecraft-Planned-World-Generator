package io.github.sirgodless.plannedworld.api.field;

/**
 * Contribution of a feature to the terrain height at one cell (design doc, section 22).
 *
 * <p>{@code kind} and {@code value} give the target height from the current height {@code g}: {@code REPLACE}
 * {@code value}, {@code ADD} {@code g + value}, {@code MAX} {@code max(g, value)}, {@code MIN} {@code min(g, value)}.
 * {@code weight} (0 to 1) is how strongly the target height applies. {@code hardness} (0 to 1) is how strongly the
 * contribution resists later contributions (lower priority) at this cell: protection of the cell becomes the
 * maximum of {@code weight * hardness} over all earlier contributions. A soft later contribution (hardness below 1)
 * applies with {@code weight * (1 - protection)}, a hard one (hardness 1) overrides soft protection and is
 * only rejected by full protection (1). Features are processed from high to low priority, ties by ID.
 */
public record Contribution(Kind kind, double value, double weight, double hardness) {

	public enum Kind { REPLACE, ADD, MAX, MIN }

	public Contribution {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("Value not finite");
		}
		if (!(weight >= 0 && weight <= 1) || !(hardness >= 0 && hardness <= 1)) {
			throw new IllegalArgumentException("Weight and hardness must be between 0 and 1");
		}
	}

	public static Contribution replace(double value, double weight, double hardness) {
		return new Contribution(Kind.REPLACE, value, weight, hardness);
	}

	public static Contribution add(double value, double weight, double hardness) {
		return new Contribution(Kind.ADD, value, weight, hardness);
	}

	/** Target height of this contribution for the current height {@code ground}. */
	public double target(double ground) {
		return switch (kind) {
			case REPLACE -> value;
			case ADD -> ground + value;
			case MAX -> Math.max(ground, value);
			case MIN -> Math.min(ground, value);
		};
	}
}
