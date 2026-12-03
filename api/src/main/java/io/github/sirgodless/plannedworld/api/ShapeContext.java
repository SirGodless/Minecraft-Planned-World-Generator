package io.github.sirgodless.plannedworld.api;

import java.util.OptionalDouble;

/**
 * Was ein {@link TerrainShaper} sieht und schreiben darf. Koordinaten sind Bloecke der Welt; die feinen
 * Schichten haben eine Zelle je Block. Features werden von hoher zu niedriger Prioritaet geformt, ein Shaper
 * sieht also das Gelaende der Features mit hoeherer Prioritaet.
 *
 * <p>Fuer Mathematik mit Winkeln und Potenzen {@code StrictMath} benutzen: {@code Math} darf je nach JIT-Stufe
 * um ein Bit abweichen und wuerde das Ergebnis vom Rechner abhaengig machen.
 */
public interface ShapeContext {

	long seed();

	PlanDocument document();

	FeatureIndex features();

	/** Hoehe der Basislandschaft, ohne Features und ohne Feindetail. */
	double baseHeight(double x, double z);

	/** Hoehe nach den bisher geformten Features, ohne Feindetail. */
	double groundHeight(double x, double z);

	/** Beitrag zur Hoehe der Zelle. Ausserhalb der Welt wirkungslos. Die Prioritaet kommt vom Feature. */
	void contribute(int x, int z, Contribution c);

	/** Setzt den Wasserspiegel der Zelle: Wasser fuellt alle Bloecke bis {@code level - 1}. Wirkt nur, wenn noch keiner gesetzt ist. */
	void setWater(int x, int z, int level);

	/** Setzt den Oberflaechenblock der Zelle (Nummer aus {@link Blocks}). Wirkt nur, wenn noch keiner gesetzt ist. */
	void setSurface(int x, int z, int block);

	/** Wie stark die Zelle schon durch Features mit hoeherer Prioritaet geschuetzt ist (0 bis 1). */
	double protection(int x, int z);

	/** Registrierter Typ zu einer ID. */
	java.util.Optional<FeatureType> featureType(Id id);

	/** Wasserspiegel der Zelle oder leer. */
	OptionalDouble waterLevel(int x, int z);

	/** Vom Shaper berechnete Werte eines Features, lesbar fuer Features mit niedrigerer Prioritaet. */
	void setAttribute(String featureId, String key, double value);

	OptionalDouble attribute(String featureId, String key);

	Rng randomFor(String featureId);

	MessageSink messages();
}
