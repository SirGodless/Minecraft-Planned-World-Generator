package io.github.sirgodless.plannedworld.core.resolve;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.api.stage.StandardStages;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import java.util.Set;

/**
 * The stage of the core that resolves conditions and dependencies and lays out plots (design doc, sections 6 to 9). The
 * runner calls {@link #resolve} and hands the result on to the stages that run after it.
 */
public final class ResolveStage implements Stage {

	private final ExtensionRegistry registry;
	private final Set<Id> reads;

	public ResolveStage(ExtensionRegistry registry, Set<Id> reads) {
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

	public ResolvedPlan resolve(StageContext context, GridIndex inputIndex) {
		return new Resolver(context, registry, inputIndex).resolve();
	}
}
