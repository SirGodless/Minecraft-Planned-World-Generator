package io.github.sirgodless.plannedworld.api;

/** Wert einer Zelle aus der Weltposition ihres Mittelpunkts. Muss rein und thread-sicher sein. */
@FunctionalInterface
public interface CellFunction {
	double apply(double x, double z);
}
