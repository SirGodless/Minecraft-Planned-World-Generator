package io.github.sirgodless.plannedworld.core.terrain;

/**
 * Eine Spalte des Gelaendes. {@code top}: oberster fester Block. {@code water}: Wasser fuellt die
 * Bloecke von {@code top + 1} bis {@code water - 1} (leer, wenn {@code water <= top + 1}).
 * {@code surface} und {@code filler}: Paletten-Nummern aus {@link Blocks}.
 */
public record Column(int top, int water, int surface, int filler, String biome) {

	public boolean underwater() {
		return water - 1 > top;
	}
}
