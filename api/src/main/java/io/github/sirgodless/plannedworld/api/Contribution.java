package io.github.sirgodless.plannedworld.api;

/**
 * Beitrag eines Features zur Gelaendehoehe an einer Zelle (Entwurf, Abschnitt 22).
 *
 * <p>{@code kind} und {@code value} ergeben die Zielhoehe aus der bisherigen Hoehe {@code g}: {@code REPLACE}
 * {@code value}, {@code ADD} {@code g + value}, {@code MAX} {@code max(g, value)}, {@code MIN} {@code min(g, value)}.
 * {@code weight} (0 bis 1) ist, wie stark die Zielhoehe wirkt. {@code hardness} (0 bis 1) ist, wie stark der
 * Beitrag Beitraege mit niedrigerer Prioritaet an dieser Zelle verdraengt: Ein Beitrag wirkt dort nur mit
 * {@code weight * (1 - Schutz)}, wobei der Schutz das Maximum aus {@code weight * hardness} aller Beitraege
 * mit hoeherer Prioritaet ist. Features werden von hoher zu niedriger Prioritaet abgearbeitet, bei
 * Gleichstand nach ID.
 */
public record Contribution(Kind kind, double value, double weight, double hardness) {

	public enum Kind { REPLACE, ADD, MAX, MIN }

	public Contribution {
		if (!Double.isFinite(value)) {
			throw new IllegalArgumentException("Wert nicht endlich");
		}
		if (!(weight >= 0 && weight <= 1) || !(hardness >= 0 && hardness <= 1)) {
			throw new IllegalArgumentException("Gewicht und Haerte muessen zwischen 0 und 1 liegen");
		}
	}

	public static Contribution replace(double value, double weight, double hardness) {
		return new Contribution(Kind.REPLACE, value, weight, hardness);
	}

	public static Contribution add(double value, double weight, double hardness) {
		return new Contribution(Kind.ADD, value, weight, hardness);
	}

	/** Zielhoehe dieses Beitrags bei bisheriger Hoehe {@code ground}. */
	public double target(double ground) {
		return switch (kind) {
			case REPLACE -> value;
			case ADD -> ground + value;
			case MAX -> Math.max(ground, value);
			case MIN -> Math.min(ground, value);
		};
	}
}
