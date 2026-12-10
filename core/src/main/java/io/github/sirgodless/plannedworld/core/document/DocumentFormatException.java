package io.github.sirgodless.plannedworld.core.document;

/** The document is not a valid plan document. */
public final class DocumentFormatException extends RuntimeException {
	public DocumentFormatException(String message) {
		super(message);
	}
}
