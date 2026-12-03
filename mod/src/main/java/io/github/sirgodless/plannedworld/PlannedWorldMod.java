package io.github.sirgodless.plannedworld;

import io.github.sirgodless.plannedworld.core.DocumentCodec;
import io.github.sirgodless.plannedworld.worldgen.ModBiomeSources;
import io.github.sirgodless.plannedworld.worldgen.ModChunkGenerators;
import io.github.sirgodless.plannedworld.worldgen.PlanProvider;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Einstiegspunkt auf Server und Client. Hier nichts Client-Spezifisches registrieren. */
public class PlannedWorldMod implements ModInitializer {

	public static final String MOD_ID = "plannedworld";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModBiomeSources.register();
		ModChunkGenerators.register();
		// Das Weltverzeichnis ist vor dem Laden der Welten bekannt; dort liegt der gebackene Plan.
		ServerLifecycleEvents.SERVER_STARTING.register(server -> PlanProvider.setWorldDir(server.getWorldPath(LevelResource.ROOT)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PlanProvider.close());
		LOGGER.info("Planned World Generator geladen (Dokumentformat {})", DocumentCodec.FORMAT_VERSION);
	}
}
