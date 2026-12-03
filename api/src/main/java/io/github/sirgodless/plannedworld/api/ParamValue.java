package io.github.sirgodless.plannedworld.api;

import java.util.List;

/** Wert eines Parameters oder Attributs. */
public sealed interface ParamValue {

	record Num(double value) implements ParamValue {
		public Num {
			if (!Double.isFinite(value)) {
				throw new IllegalArgumentException("Zahl nicht endlich");
			}
		}
	}

	record Int(long value) implements ParamValue {
	}

	record Bool(boolean value) implements ParamValue {
	}

	record Text(String value) implements ParamValue {
	}

	/** Eintrag aus einer festen Auswahl. */
	record Choice(String value) implements ParamValue {
	}

	record Vec(List<Double> values) implements ParamValue {
		public Vec {
			for (double v : values) {
				if (!Double.isFinite(v)) {
					throw new IllegalArgumentException("Vektor nicht endlich");
				}
			}
			values = List.copyOf(values);
		}
	}

	/** Verweis auf ein Feature ueber seine ID. */
	record Ref(String featureId) implements ParamValue {
	}
}
