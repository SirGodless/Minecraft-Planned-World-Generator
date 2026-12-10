package io.github.sirgodless.plannedworld.core.document;

/** Error while reading a plan document in the text format, with line number (from 1). */
public final class DocumentTextException extends RuntimeException {

	private final int line;

	public DocumentTextException(int line, String message) {
		super("Line " + line + ": " + message);
		this.line = line;
	}

	public int line() {
		return line;
	}
}
