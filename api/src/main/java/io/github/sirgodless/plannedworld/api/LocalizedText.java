package io.github.sirgodless.plannedworld.api;

import java.util.List;

/** Text for humans: translation key with parameters (design doc, localization from the start). */
public record LocalizedText(String key, List<String> args) {

	public LocalizedText {
		args = List.copyOf(args);
	}

	public static LocalizedText of(String key, String... args) {
		return new LocalizedText(key, List.of(args));
	}
}
