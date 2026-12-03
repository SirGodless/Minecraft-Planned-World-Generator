package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.ResolvedPlan;
import io.github.sirgodless.plannedworld.api.Stage;
import io.github.sirgodless.plannedworld.api.StageContext;
import io.github.sirgodless.plannedworld.api.StandardStages;
import java.util.Set;

/**
 * The stage of the core that resolves conditions and dependencies and lays out plots (design doc, sections 6 to 9). The
 * runner calls {@link #resolve} and hands the result on to the stages that run after it.
 */
final class ResolveStage implements Stage {

	private final ExtensionRegistry registry;
	private final Set<Id> reads;

	ResolveStage(ExtensionRegistry registry, Set<Id> reads) {
		this.registry = registry;
		this.reads = Set.copyOf(reads);
	}

	@Override
	public Id id() {
		return StandardStages.RESOLVE;
	}

	@Override
	public Set<Id> readsFields() {
		return reads;
	}

	@Override
	public void run(StageContext context) {
		throw new UnsupportedOperationException("The resolution is started by the runner (resolve)");
	}

	ResolvedPlan resolve(StageContext context, GridIndex inputIndex) {
		return new Resolver(context, registry, inputIndex).resolve();
	}
}
