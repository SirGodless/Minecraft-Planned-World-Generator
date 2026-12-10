package io.github.sirgodless.plannedworld.api.generate;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.Plot;
import java.util.Optional;
import java.util.Set;

/**
 * A parent type provides plots for children that the core creates (design doc, section 8). The core calls the provider
 * after the plots of the fixed children are reserved, for each new child in a fixed order (dependencies first,
 * then priority, then ID). Empty means: no free plot.
 */
public interface PlotProvider {

	default Set<Id> readsFields() {
		return Set.of();
	}

	Optional<Plot> place(PlotContext context);
}
