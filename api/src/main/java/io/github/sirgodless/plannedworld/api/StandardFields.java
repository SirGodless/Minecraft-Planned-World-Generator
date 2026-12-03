package io.github.sirgodless.plannedworld.api;

/**
 * Felder, die die Basislandschaft liefert und das Gelaende liest. Weitere Erweiterungen duerfen sie
 * lesen und mit ihren Beitraegen veraendern (Entwurf, Abschnitt 10).
 */
public final class StandardFields {

	private StandardFields() {
	}

	/** Gelaendehoehe in Bloecken (ohne Feindetail). */
	public static final Id HEIGHT = new Id("plannedworld", "height");

	/** Feuchte von 0 bis 1. */
	public static final Id MOISTURE = new Id("plannedworld", "moisture");

	/** Temperatur von 0 (kalt) bis 1 (heiss). */
	public static final Id TEMPERATURE = new Id("plannedworld", "temperature");
}
