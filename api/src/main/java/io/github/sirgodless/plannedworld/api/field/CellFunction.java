package io.github.sirgodless.plannedworld.api.field;

/** Value of a cell from the world position of its center. Must be pure and thread-safe. */
@FunctionalInterface
public interface CellFunction {
	double apply(double x, double z);
}
