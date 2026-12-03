package io.github.sirgodless.plannedworld.api;

import java.util.List;

/** Text fuer Menschen: Uebersetzungsschluessel mit Parametern (Entwurf, Lokalisierung von Anfang an). */
public record LocalizedText(String key, List<String> args) {

	public LocalizedText {
		args = List.copyOf(args);
	}

	public static LocalizedText of(String key, String... args) {
		return new LocalizedText(key, List.of(args));
	}
}
