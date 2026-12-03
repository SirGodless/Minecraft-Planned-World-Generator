package io.github.sirgodless.plannedworld.core;

/** Fehler beim Lesen eines Plan-Dokuments im Textformat, mit Zeilennummer (ab 1). */
public final class DocumentTextException extends RuntimeException {

	private final int line;

	public DocumentTextException(int line, String message) {
		super("Zeile " + line + ": " + message);
		this.line = line;
	}

	public int line() {
		return line;
	}
}
