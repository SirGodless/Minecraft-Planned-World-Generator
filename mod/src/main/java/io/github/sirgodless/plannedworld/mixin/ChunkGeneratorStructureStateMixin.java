package io.github.sirgodless.plannedworld.mixin;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * SPIKE 4: Struktursets sind global. Damit Vanillas zufaellige Doerfer in einer Planwelt nicht zusaetzlich entstehen,
 * wird das Vanilla-Set "minecraft:villages" aus der Liste der moeglichen Sets entfernt.
 *
 * <p>Im Spike gilt das fuer jede Welt dieser Mod. Fuer den echten Einsatz muss die Bedingung "ist eine Planwelt" an die
 * eigene BiomeSource oder die Generator-Einstellungen gebunden werden.
 */
@Mixin(ChunkGeneratorStructureState.class)
public abstract class ChunkGeneratorStructureStateMixin {

	private static final ResourceKey<StructureSet> VANILLA_VILLAGES = ResourceKey.create(
			Registries.STRUCTURE_SET, Identifier.withDefaultNamespace("villages"));

	@ModifyVariable(method = "createForNormal", at = @At("STORE"), ordinal = 0)
	private static List<Holder<StructureSet>> plannedworld$dropVanillaVillages(List<Holder<StructureSet>> structures) {
		List<Holder<StructureSet>> filtered = structures.stream().filter(set -> !set.is(VANILLA_VILLAGES)).toList();
		PlannedWorldMod.LOGGER.info("[spike] Struktursets: {} moeglich, {} nach Entfernen von minecraft:villages", structures.size(), filtered.size());
		return filtered;
	}
}
