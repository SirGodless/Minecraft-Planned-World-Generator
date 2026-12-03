package io.github.sirgodless.plannedworld.api;

import java.util.Set;

/**
 * Berechnungsstufe (Entwurf, Abschnitt 10). Sie nennt, welche Felder sie liest und schreibt. Der Kern
 * ordnet die Reihenfolge selbst und verweigert Zugriffe auf nicht genannte Felder.
 */
public interface Stage {

	Id id();

	default Set<Id> readsFields() {
		return Set.of();
	}

	default Set<Id> writesFields() {
		return Set.of();
	}

	/** Zusaetzliche Reihenfolge, wenn sie nicht aus Feldern folgt. */
	default Set<Id> runsAfter() {
		return Set.of();
	}

	void run(StageContext context);
}
