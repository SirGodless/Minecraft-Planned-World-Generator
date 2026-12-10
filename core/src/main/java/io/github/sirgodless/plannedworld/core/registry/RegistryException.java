package io.github.sirgodless.plannedworld.core.registry;

/** Error in the registrations. Names the extension it comes from (design doc, section 25). */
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
