package io.github.sirgodless.plannedworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.sirgodless.plannedworld.spike.SpikeSettlementPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * SPIKE 4: Vanilla waehlt die Drehung des Startstuecks zufaellig. Dieser eine Aufruf wird umgeleitet: Hat der Plan fuer den
 * Chunk eine Ausrichtung, gilt sie. Der Zufallsaufruf selbst wird weiterhin gemacht, damit alle spaeteren Zufallswerte gleich bleiben.
 */
@Mixin(JigsawPlacement.class)
public abstract class JigsawPlacementMixin {

	@WrapOperation(
			method = "addPieces",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Rotation;getRandom(Lnet/minecraft/util/RandomSource;)Lnet/minecraft/world/level/block/Rotation;")
	)
	private static Rotation plannedworld$planRotation(RandomSource random, Operation<Rotation> original, @Local(argsOnly = true) BlockPos position) {
		Rotation vanilla = original.call(random);
		return SpikeSettlementPlan.rotationForChunk(Math.floorDiv(position.getX(), 16), Math.floorDiv(position.getZ(), 16)).orElse(vanilla);
	}
}
