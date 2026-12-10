package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import java.util.Map;

/** Read access to fields, from memory or from disk. Must be thread-safe. */
public interface FieldSource {

	/** Bilinear value at a world position in blocks. */
	double sample(Id field, double x, double z);

	/** Value of the cell that contains the world position, without interpolation. */
	double nearest(Id field, double x, double z);

	/** Source over fields in memory (tests, preview). */
	static FieldSource of(Map<Id, ? extends FieldGrid> fields) {
		return new FieldSource() {
			@Override
			public double sample(Id field, double x, double z) {
				return fields.get(field).sample(x, z);
			}

			@Override
			public double nearest(Id field, double x, double z) {
				return fields.get(field).nearest(x, z);
			}
		};
	}
}
