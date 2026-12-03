package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.ParamValue;

/** Gemeinsame Pruefhilfen fuer Parameter. */
final class Validation {

	private Validation() {
	}

	static boolean kindMatches(FeatureType.ParamKind kind, ParamValue v) {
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

	/** Zahlenwert fuer Grenzpruefungen, sonst null. */
	static Double numeric(ParamValue v) {
		if (v instanceof ParamValue.Num n) {
			return n.value();
		}
		if (v instanceof ParamValue.Int i) {
			return (double) i.value();
		}
		return null;
	}
}
