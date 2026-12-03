package io.github.sirgodless.plannedworld.core;

/** Vorhersage von Speicher- und Platzbedarf, bevor gebacken wird. Obergrenzen, keine genauen Werte. */
public record BakeEstimate(long worldSize, int fieldCount, long cellsTotal, long memoryBytes, long diskBytes) {
}
