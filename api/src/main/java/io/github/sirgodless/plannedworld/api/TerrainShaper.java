package io.github.sirgodless.plannedworld.api;

/** Formt das Gelaende fuer ein Feature (Entwurf, Abschnitt 5: Beitrag zu Feldern). Muss deterministisch sein. */
@FunctionalInterface
public interface TerrainShaper {

	void shape(ShapeContext context, PlacedFeature feature);
}
