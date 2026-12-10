package io.github.sirgodless.plannedworld.core.registry;

/** The document names an extension that is not loaded. Server start aborts because of it. */
public final class MissingExtensionException extends RuntimeException {

	private final String extension;

	public MissingExtensionException(String extension, String version) {
		super("Extension missing: " + extension + " (version " + version + ") is required by the plan document");
		this.extension = extension;
	}

	public String extension() {
		return extension;
	}
}
