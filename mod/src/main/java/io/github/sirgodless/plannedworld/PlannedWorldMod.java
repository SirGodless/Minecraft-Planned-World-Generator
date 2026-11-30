package io.github.sirgodless.plannedworld;

import io.github.sirgodless.plannedworld.planner.PlannerInfo;
import io.github.sirgodless.plannedworld.spike.Spike8Probe;
import io.github.sirgodless.plannedworld.spike.SpikeSelfTest;
import io.github.sirgodless.plannedworld.worldgen.ModBiomeSources;
import io.github.sirgodless.plannedworld.worldgen.ModDensityFunctions;
import io.github.sirgodless.plannedworld.worldgen.ModStructures;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Einstiegspunkt auf Server und Client. Hier nichts Client-Spezifisches registrieren. */
public class PlannedWorldMod implements ModInitializer {

	public static final String MOD_ID = "plannedworld";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModDensityFunctions.register();
		ModStructures.register();
		ModBiomeSources.register();
		SpikeSelfTest.register();
		Spike8Probe.register();
		ServerLifecycleEvents.SERVER_STARTING.register(server -> LOGGER.info("[spike] Ereignis SERVER_STARTING"));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> LOGGER.info("[spike] Ereignis SERVER_STARTED"));
		LOGGER.info("Planned World Generator geladen (Planformat {})", PlannerInfo.PLAN_FORMAT_VERSION);
	}
}
