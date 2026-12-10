package io.github.sirgodless.plannedworld.api.condition;

import io.github.sirgodless.plannedworld.api.LocalizedText;

/**
 * Result of a condition: yes or no, a weight (probability in the random mode, 1 by default) and a reason as
 * text for humans (design doc, section 6). The reason may be {@code null} if the condition is fulfilled.
 */
public record ConditionResult(boolean ok, double weight, LocalizedText reason) {

	public ConditionResult {
		if (!(weight >= 0) || !Double.isFinite(weight)) {
			throw new IllegalArgumentException("Weight must be finite and not negative");
		}
		if (!ok && reason == null) {
			throw new IllegalArgumentException("A failed condition needs a reason");
		}
	}

	public static ConditionResult pass() {
		return new ConditionResult(true, 1, null);
	}

	public static ConditionResult pass(double weight) {
		return new ConditionResult(true, weight, null);
	}

	public static ConditionResult fail(LocalizedText reason) {
		return new ConditionResult(false, 0, reason);
	}
}
