package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;
import java.util.List;
import java.util.Optional;

/** Read-only spatial index over all features (children included). Lists are sorted by feature ID. */
public interface FeatureIndex {

	List<PlacedFeature> query(Box box);

	Optional<PlacedFeature> byId(String id);

	List<PlacedFeature> byType(Id type);

	List<PlacedFeature> all();
}
