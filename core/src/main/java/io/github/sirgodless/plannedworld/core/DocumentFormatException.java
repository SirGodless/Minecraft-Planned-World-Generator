package io.github.sirgodless.plannedworld.core;

/** Das Dokument ist kein gueltiges Plan-Dokument. */
public final class DocumentFormatException extends RuntimeException {
	public DocumentFormatException(String message) {
		super(message);
	}
}
