package io.github.sirgodless.plannedworld.spike;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * SPIKE 8: Hilfe fuer den Test, ob Vanilla-Clients beitreten koennen. Nur aktiv mit {@code -Pspike8=plain} oder {@code -Pspike8=control}.
 *
 * <p>Modus "control" registriert einen Dummy-Soundevent in einer von Fabric synchronisierten Registry. Das ist die Positivkontrolle:
 * Dann muss der Server einen Client ohne Fabric abweisen. Zeigt der Test das nicht, taugt er nicht zum Nachweis.
 */
public final class Spike8Probe {

	private Spike8Probe() {
	}

	public static void register() {
		String mode = System.getProperty("plannedworld.spike.probe8");
		if (mode == null) {
			return;
		}
		if (mode.equals("control")) {
			Identifier id = Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "spike8_control");
			Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			var map = RegistrySyncManager.createAndPopulateRegistryMap();
			PlannedWorldMod.LOGGER.info("[spike8] Modus {}: Fabric-Registry-Sync-Map {}", mode,
					map == null ? "null (nichts zu synchronisieren, Vanilla-Clients werden von Fabric nicht abgewiesen)" : "mit Registries " + map.keySet());
		});
	}
}
