package io.github.sirgodless.plannedworld.api.stage;

import io.github.sirgodless.plannedworld.api.Id;

/** Stages that the core itself brings along (design doc, section 10). */
public final class StandardStages {

	private StandardStages() {
	}

	/**
	 * Resolves conditions and dependencies and lays out the plots. It runs after all stages that write the fields
	 * that conditions read. Stages that need the result name it in {@code runsAfter}.
	 */
	public static final Id RESOLVE = new Id("plannedworld", "resolve");
}
