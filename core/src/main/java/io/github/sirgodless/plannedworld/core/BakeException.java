package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.LocalizedText;

/** Backen oder Laden eines gebackenen Plans ist fehlgeschlagen. Der Text ist fuer Menschen gedacht. */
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
