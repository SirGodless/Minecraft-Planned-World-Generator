package io.github.sirgodless.plannedworld.core;

/** Das Dokument nennt eine Erweiterung, die nicht geladen ist. Der Serverstart bricht damit ab. */
public final class MissingExtensionException extends RuntimeException {

	private final String extension;

	public MissingExtensionException(String extension, String version) {
		super("Erweiterung fehlt: " + extension + " (Version " + version + ") wird vom Plan-Dokument benoetigt");
		this.extension = extension;
	}

	public String extension() {
		return extension;
	}
}
