package io.github.sirgodless.plannedworld.api.model;

import java.util.List;

/** Value of a parameter or attribute. */
public sealed interface ParamValue {

	record Num(double value) implements ParamValue {
		public Num {
			if (!Double.isFinite(value)) {
				throw new IllegalArgumentException("Number not finite");
			}
		}
	}

	record Int(long value) implements ParamValue {
	}

	record Bool(boolean value) implements ParamValue {
	}

	record Text(String value) implements ParamValue {
	}

	/** Entry from a fixed set of choices. */
	record Choice(String value) implements ParamValue {
	}

	record Vec(List<Double> values) implements ParamValue {
		public Vec {
			for (double v : values) {
				if (!Double.isFinite(v)) {
					throw new IllegalArgumentException("Vector not finite");
				}
			}
			values = List.copyOf(values);
		}
	}

	/** Reference to a feature by its ID. */
	record Ref(String featureId) implements ParamValue {
	}
}
