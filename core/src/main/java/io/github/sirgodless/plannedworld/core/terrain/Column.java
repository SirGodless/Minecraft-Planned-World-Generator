package io.github.sirgodless.plannedworld.core.terrain;

/**
 * One column of the terrain. {@code top}: topmost solid block. {@code water}: water fills the
 * blocks from {@code top + 1} to {@code water - 1} (empty if {@code water <= top + 1}).
 * {@code surface} and {@code filler}: palette numbers from {@link Blocks}.
 */
public record Column(int top, int water, int surface, int filler, String biome) {

	public boolean underwater() {
		return water - 1 > top;
	}
}
