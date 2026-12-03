package io.github.sirgodless.plannedworld.api;

/** Hier registriert eine Erweiterung ihre Typen, Felder und Stufen. */
public interface Registry {
	void featureType(FeatureType type);

	void field(FieldDef field);

	void stage(Stage stage);
}
