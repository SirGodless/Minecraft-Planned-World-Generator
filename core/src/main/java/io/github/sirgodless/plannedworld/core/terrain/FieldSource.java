package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.FieldGrid;
import io.github.sirgodless.plannedworld.api.Id;
import java.util.Map;

/** Lesender Zugriff auf Felder, aus dem Speicher oder von der Platte. Muss thread-sicher sein. */
public interface FieldSource {

	/** Bilinearer Wert an einer Weltposition in Bloecken. */
	double sample(Id field, double x, double z);

	/** Wert der Zelle, in der die Weltposition liegt, ohne Interpolation. */
	double nearest(Id field, double x, double z);

	/** Quelle ueber Felder im Speicher (Tests, Vorschau). */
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
