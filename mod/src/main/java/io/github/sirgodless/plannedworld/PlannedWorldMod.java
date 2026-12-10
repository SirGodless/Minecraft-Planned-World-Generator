package io.github.sirgodless.plannedworld;

import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.debug.HoloCommand;
import io.github.sirgodless.plannedworld.debug.LocateCommand;
import io.github.sirgodless.plannedworld.map.MapPayloads;
import io.github.sirgodless.plannedworld.map.MapServer;
import io.github.sirgodless.plannedworld.worldgen.ModBiomeSources;
import io.github.sirgodless.plannedworld.worldgen.ModChunkGenerators;
import io.github.sirgodless.plannedworld.worldgen.PlanProvider;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entry point on server and client. Do not register anything client-specific here. */
public class PlannedWorldMod implements ModInitializer {

	public static final String MOD_ID = "plannedworld";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModBiomeSources.register();
		ModChunkGenerators.register();
		HoloCommand.register();
		LocateCommand.register();
		MapPayloads.register();
		MapServer.register();
		io.github.sirgodless.plannedworld.map.LayerServer.register();
		// The world directory is known before the worlds are loaded; the baked plan lives there.
		ServerLifecycleEvents.SERVER_STARTING.register(server -> PlanProvider.setWorldDir(server.getWorldPath(LevelResource.ROOT)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PlanProvider.close());
		LOGGER.info("Planned World Generator loaded (document format {})", DocumentCodec.FORMAT_VERSION);
	}
}
