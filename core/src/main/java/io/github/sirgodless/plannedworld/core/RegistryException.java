package io.github.sirgodless.plannedworld.core;

/** Fehler in den Registrierungen. Nennt die Erweiterung, aus der er stammt (Entwurf, Abschnitt 25). */
public final class RegistryException extends RuntimeException {

	private final String extension;

	public RegistryException(String extension, String message) {
		super("[" + extension + "] " + message);
		this.extension = extension;
	}

	public String extension() {
		return extension;
	}
}
