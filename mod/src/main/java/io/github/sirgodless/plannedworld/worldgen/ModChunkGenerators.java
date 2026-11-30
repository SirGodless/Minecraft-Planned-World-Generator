package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Registriert den eigenen Chunk-Generator. */
public final class ModChunkGenerators {

	private ModChunkGenerators() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "planned"), PlannedChunkGenerator.CODEC);
	}
}
