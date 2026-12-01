package io.github.sirgodless.plannedworld.planner;

import java.util.List;
import java.util.function.Consumer;

/**
 * Stufe A des Weltplans: berechnet den Grobplan aus einer Konfiguration. Rein funktional und deterministisch, ohne Minecraft.
 *
 * <p>Reihenfolge (Spec, Abschnitt "Architektur"): Hoehen, Hydrologie, Klima und Biome, Siedlungen, Strassen.
 * Die Feuchte im Klimamodell kommt aus Niederschlag und Wassernaehe, trockene Biome entstehen so abseits der Fluesse.
 */
public final class Planner {

	private Planner() {
	}

	public static Plan plan(PlanConfig config) {
		return plan(config, BiomeTable.defaults(), s -> { });
	}

	/** @param log nimmt eine Zeile je Schritt mit Zeitangabe entgegen (zum Beispiel fuer die Kommandozeile) */
	public static Plan plan(PlanConfig config, BiomeTable biomes, Consumer<String> log) {
		final int n = config.gridSize();
		final double cell = config.cellSizeBlocks();
		long t = System.nanoTime();

		float[] h0 = TerrainStage.generate(config);
		t = lap(log, "1 Hoehen und Landmaske", t);

		float[] temperature = ClimateStage.temperature(config, h0);
		float[] precip = ClimateStage.precipitation(config, h0);
		t = lap(log, "2a Temperatur und Niederschlag", t);

		HydrologyStage.Result hy = HydrologyStage.compute(config, h0, precip);
		t = lap(log, "2b Hydrologie: Senken fuellen, Fluesse, Seen (" + hy.rivers.size() + " Fluesse, " + hy.lakes.size() + " Seen)", t);

		float[] h = hy.height;
		boolean[] water = new boolean[n * n];
		for (int i = 0; i < water.length; i++) {
			water[i] = hy.flags[i] != 0;
		}
		float[] distToWater = Distance.transform(water, n);
		float[] moisture = ClimateStage.moisture(config, precip, distToWater);
		byte[] biome = ClimateStage.classify(config, biomes, h, temperature, moisture);
		List<String> biomeIds = biomes.ids();
		t = lap(log, "3 Klima und Biome", t);

		float[] slope = TerrainStage.slope(h, n, cell);
		List<Plan.Settlement> settlements = SettlementStage.place(config, h, slope, hy.flags, biome, biomeIds, distToWater);
		t = lap(log, "4 Siedlungsplaetze (" + settlements.size() + ")", t);

		RoadStage.Result roads = RoadStage.build(config, h, slope, hy.flags, biome, biomeIds, hy.riverWidth, settlements);
		lap(log, "5 Strassen per Pfadsuche (" + roads.roads().size() + " Strassen, " + roads.crossings().size() + " Querungen)", t);

		return new Plan(config, h, hy.waterLevel, biome, hy.flags, hy.flow, biomeIds, hy.rivers, hy.lakes, settlements, roads.roads(), roads.crossings());
	}

	private static long lap(Consumer<String> log, String label, long since) {
		long now = System.nanoTime();
		log.accept(String.format("%-90s %6d ms", label, (now - since) / 1_000_000));
		return System.nanoTime();
	}
}
