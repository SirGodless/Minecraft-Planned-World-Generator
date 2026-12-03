package io.github.sirgodless.plannedworld.core.terrain;

/** Looks for a start point: the nearest dry land around the world center, not on a beach and not in the mountains. */
public final class Spawn {

	private Spawn() {
	}

	/** Returns {@code {x, z}} in blocks. If there is no land within {@code maxRadius}, the world center. */
	public static int[] find(TerrainSampler sampler, int maxRadius) {
		int sea = sampler.seaLevel();
		for (int ring = 0; ring * 32 <= maxRadius; ring++) {
			int r = ring * 32;
			// Square ring with side length 2r, step 32 blocks
			for (int i = -ring; i <= ring; i++) {
				for (int j = -ring; j <= ring; j++) {
					if (Math.max(Math.abs(i), Math.abs(j)) != ring) {
						continue;
					}
					int x = i * 32;
					int z = j * 32;
					Column c = sampler.column(x, z);
					if (!c.underwater() && c.top() >= sea + 2 && c.top() <= sea + 40 && isPlain(c.biome())) {
						return new int[] {x, z};
					}
				}
			}
			if (r < 0) {
				break;
			}
		}
		return new int[] {0, 0};
	}

	private static boolean isPlain(String biome) {
		return switch (biome) {
			case "minecraft:plains", "minecraft:forest", "minecraft:taiga", "minecraft:snowy_plains", "minecraft:savanna",
					"minecraft:desert", "minecraft:dark_forest", "minecraft:snowy_taiga" -> true;
			default -> false;
		};
	}
}
