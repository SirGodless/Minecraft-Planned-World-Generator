package io.github.sirgodless.plannedworld.api;

/** Lesende Sicht einer Stufe auf Dokument, Index, Felder und Zufall. */
public interface StageContext {

	long seed();

	long worldSize();

	PlanDocument document();

	FeatureIndex features();

	/** Feld nach ID. Nur Felder, die die Stufe als gelesen oder geschrieben nennt. */
	FieldGrid field(Id id);

	/** Zufallsstrom aus Seed und Feature-ID, unabhaengig von der Berechnungsreihenfolge. */
	Rng randomFor(String featureId);

	/** Zufallsstrom aus Seed und Stufen-ID. */
	Rng randomForStage();

	/** Registrierter Typ zu einer ID, damit Stufen Tags, Parameter und Anspruechen anderer Features nachschlagen koennen. */
	java.util.Optional<FeatureType> featureType(Id id);

	MessageSink messages();
}
