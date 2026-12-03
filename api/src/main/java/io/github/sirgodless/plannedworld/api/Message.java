package io.github.sirgodless.plannedworld.api;

/** Message about the document or a feature (design doc, section 9). {@code source}: the extension it comes from. */
public record Message(Severity severity, String featureId, String source, LocalizedText text) {

	public enum Severity { WARNING, ERROR, NOT_GENERATED }

	public static Message warning(String featureId, String source, LocalizedText text) {
		return new Message(Severity.WARNING, featureId, source, text);
	}

	public static Message error(String featureId, String source, LocalizedText text) {
		return new Message(Severity.ERROR, featureId, source, text);
	}
}
