package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Registriert die eigenen DensityFunction-Typen. */
public final class ModDensityFunctions {

	private ModDensityFunctions() {
	}

	public static void register() {
		Registry.register(
				BuiltInRegistries.DENSITY_FUNCTION_TYPE,
				Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "plan_height"),
				PlanHeightFunction.CODEC
		);
	}
}
