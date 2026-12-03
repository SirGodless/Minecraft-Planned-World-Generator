package io.github.sirgodless.plannedworld.core.terrain;

/** Sucht einen Startpunkt: das naechste trockene Land um die Weltmitte, nicht am Strand und nicht im Gebirge. */
public final class Spawn {

	private Spawn() {
	}

	/** Gibt {@code {x, z}} in Bloecken zurueck. Gibt es kein Land in {@code maxRadius}, die Weltmitte. */
	public static int[] find(TerrainSampler sampler, int maxRadius) {
		int sea = sampler.seaLevel();
		for (int ring = 0; ring * 32 <= maxRadius; ring++) {
			int r = ring * 32;
			// Quadratischer Ring mit Seitenlaenge 2r, Schritt 32 Bloecke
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
