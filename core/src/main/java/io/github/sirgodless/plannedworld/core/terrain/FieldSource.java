package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.Id;

/** Lesender Zugriff auf Felder, aus dem Speicher oder von der Platte. Muss thread-sicher sein. */
public interface FieldSource {

	/** Bilinearer Wert an einer Weltposition in Bloecken. */
	double sample(Id field, double x, double z);
}
