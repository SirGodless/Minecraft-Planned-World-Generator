package io.github.sirgodless.plannedworld.api;

/** Registrierung eines Feldes (Schicht auf dem Raster, Entwurf, Abschnitt 10). */
public record FieldDef(Id id, int cellBlocks, double defaultValue) {

	public FieldDef {
		if (cellBlocks <= 0) {
			throw new IllegalArgumentException("Zellgroesse muss positiv sein");
		}
		if (!Double.isFinite(defaultValue)) {
			throw new IllegalArgumentException("Standardwert nicht endlich");
		}
	}
}
