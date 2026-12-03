package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.LocalizedText;

/** Das Backen wurde vor dem Start abgelehnt, weil Speicher oder Platz nicht reichen. Es wurde nichts veraendert. */
public final class BakeRejectedException extends BakeException {

	public BakeRejectedException(LocalizedText text) {
		super(text);
	}
}
