package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.LocalizedText;

/** Baking was rejected before it started because memory or disk space is insufficient. Nothing was changed. */
public final class BakeRejectedException extends BakeException {

	public BakeRejectedException(LocalizedText text) {
		super(text);
	}
}
