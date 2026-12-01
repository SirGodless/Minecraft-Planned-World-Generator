package io.github.sirgodless.plannedworld;

import io.github.sirgodless.plannedworld.planner.PlannerInfo;
import io.github.sirgodless.plannedworld.worldgen.ModBiomeSources;
import io.github.sirgodless.plannedworld.worldgen.ModChunkGenerators;
import io.github.sirgodless.plannedworld.worldgen.ModStructures;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Einstiegspunkt auf Server und Client. Hier nichts Client-Spezifisches registrieren. */
public class PlannedWorldMod implements ModInitializer {

	public static final String MOD_ID = "plannedworld";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModStructures.register();
		ModBiomeSources.register();
		ModChunkGenerators.register();
		LOGGER.info("Planned World Generator geladen (Planformat {})", PlannerInfo.PLAN_FORMAT_VERSION);
	}
}
