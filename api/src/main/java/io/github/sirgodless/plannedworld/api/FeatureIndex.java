package io.github.sirgodless.plannedworld.api;

import java.util.List;
import java.util.Optional;

/** Lesender Raumindex ueber alle Features (auch Kinder). Listen sind nach Feature-ID sortiert. */
public interface FeatureIndex {

	List<PlacedFeature> query(Box box);

	Optional<PlacedFeature> byId(String id);

	List<PlacedFeature> byType(Id type);

	List<PlacedFeature> all();
}
