package io.github.sirgodless.plannedworld.api;

import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.stage.Stage;

/** An extension registers its types, fields and stages here. */
public interface Registry {
	void featureType(FeatureType type);

	void field(FieldDef field);

	void stage(Stage stage);

	void condition(Condition condition);

	/** Random mode: creates features from the seed (see {@link FeatureGenerator}). */
	void generator(FeatureGenerator generator);
}
