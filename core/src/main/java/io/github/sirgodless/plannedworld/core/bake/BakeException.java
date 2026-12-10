package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.LocalizedText;

/** Baking or loading a baked plan failed. The text is meant for humans. */
public class BakeException extends RuntimeException {

	private final LocalizedText text;

	public BakeException(LocalizedText text, Throwable cause) {
		super(text.key() + " " + text.args(), cause);
		this.text = text;
	}

	public BakeException(LocalizedText text) {
		this(text, null);
	}

	public LocalizedText text() {
		return text;
	}
}
