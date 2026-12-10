package io.github.sirgodless.plannedworld.core.bake;

/** Forecast of memory and disk requirements before baking. Upper bounds, not exact values. */
public record BakeEstimate(long worldSize, int fieldCount, long cellsTotal, long memoryBytes, long diskBytes) {
}
