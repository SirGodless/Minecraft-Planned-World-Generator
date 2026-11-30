package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Registriert die eigenen Strukturplatzierungs-Typen. */
public final class ModStructures {

	private ModStructures() {
	}

	public static void register() {
		Registry.register(
				BuiltInRegistries.STRUCTURE_PLACEMENT,
				Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "plan_nodes"),
				PlanNodesPlacement.CODEC
		);
	}
}
