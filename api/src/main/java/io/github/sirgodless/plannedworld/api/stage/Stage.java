package io.github.sirgodless.plannedworld.api.stage;

import io.github.sirgodless.plannedworld.api.Id;
import java.util.Set;

/**
 * Computation stage (design doc, section 10). It names which fields it reads and writes. The core
 * orders the sequence itself and refuses access to fields that are not named.
 */
public interface Stage {

	Id id();

	default Set<Id> readsFields() {
		return Set.of();
	}

	default Set<Id> writesFields() {
		return Set.of();
	}

	/**
	 * Fields that the stage reads at its own place in the order. Unlike {@link #readsFields()} they do not
	 * make the stage wait for every writer: stages that run after it by {@code runsAfter} are not waited for.
	 * The stage needs a {@code runsAfter} for the stages whose result it wants to see.
	 */
	default Set<Id> observesFields() {
		return Set.of();
	}

	/** Additional ordering, if it does not follow from fields. */
	default Set<Id> runsAfter() {
		return Set.of();
	}

	void run(StageContext context);
}
