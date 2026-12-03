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

	/** Zielhoehe der Features (feines Feld, eine Zelle je Block). Gilt dort, wo {@link #TERRAIN_WEIGHT} groesser 0 ist. */
	public static final Id TERRAIN_TARGET = new Id("plannedworld", "terrain_target");

	/** Wie stark die Zielhoehe wirkt (0 bis 1, feines Feld). */
	public static final Id TERRAIN_WEIGHT = new Id("plannedworld", "terrain_weight");

	/** Schutz vor Beitraegen niedrigerer Prioritaet (0 bis 1, feines Feld, nur beim Backen noetig). */
	public static final Id TERRAIN_PROTECT = new Id("plannedworld", "terrain_protect");

	/** Wasserspiegel von Fluessen und Seen (feines Feld). {@link #NO_WATER}, wo keiner gesetzt ist. */
	public static final Id WATER_LEVEL = new Id("plannedworld", "water_level");

	/** Oberflaechenblock aus {@link Blocks} (feines Feld), 0 wenn der Block aus dem Biom folgt. */
	public static final Id SURFACE = new Id("plannedworld", "surface");

	public static final double NO_WATER = -32768;
}
