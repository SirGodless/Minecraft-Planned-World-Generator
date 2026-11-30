package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Registriert die eigenen Biom-Quellen. */
public final class ModBiomeSources {

	private ModBiomeSources() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.BIOME_SOURCE, Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "plan"), PlanBiomeSource.CODEC);
	}
}
