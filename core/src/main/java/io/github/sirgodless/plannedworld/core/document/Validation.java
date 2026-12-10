package io.github.sirgodless.plannedworld.core.document;

import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.ParamValue;

/** Shared check helpers for parameters. */
public final class Validation {

	private Validation() {
	}

	public static boolean kindMatches(FeatureType.ParamKind kind, ParamValue v) {
		return switch (kind) {
			case NUMBER -> v instanceof ParamValue.Num || v instanceof ParamValue.Int;
			case INTEGER -> v instanceof ParamValue.Int;
			case BOOLEAN -> v instanceof ParamValue.Bool;
			case TEXT -> v instanceof ParamValue.Text;
			case CHOICE -> v instanceof ParamValue.Choice;
			case VECTOR -> v instanceof ParamValue.Vec;
			case REFERENCE -> v instanceof ParamValue.Ref;
		};
	}

	/** Number value for bound checks, otherwise null. */
	public static Double numeric(ParamValue v) {
		if (v instanceof ParamValue.Num n) {
			return n.value();
		}
		if (v instanceof ParamValue.Int i) {
			return (double) i.value();
		}
		return null;
	}
}
