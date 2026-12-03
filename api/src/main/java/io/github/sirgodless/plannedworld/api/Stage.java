package io.github.sirgodless.plannedworld.api;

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

	/** Additional ordering, if it does not follow from fields. */
	default Set<Id> runsAfter() {
		return Set.of();
	}

	void run(StageContext context);
}
