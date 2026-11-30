package io.github.sirgodless.plannedworld.mixin;

import com.google.common.base.Suppliers;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.worldgen.PlanFluidPicker;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * SPIKE 3: Hakt sich in den Vanilla-Noise-Generator ein (kein eigener ChunkGenerator) und ersetzt nur fuer unsere
 * Noise Settings den fest verdrahteten Fluid-Picker.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorMixin {

	@Unique
	private static final ResourceKey<NoiseGeneratorSettings> PLANNED_SETTINGS = ResourceKey.create(
			Registries.NOISE_SETTINGS, Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "overworld"));

	@Unique
	private static final ResourceKey<NoiseGeneratorSettings> PLANNED_TALL_SETTINGS = ResourceKey.create(
			Registries.NOISE_SETTINGS, Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "overworld_tall"));

	@Shadow
	@Final
	@Mutable
	private Supplier<Aquifer.FluidPicker> globalFluidPicker;

	@Shadow
	@Final
	private Holder<NoiseGeneratorSettings> settings;

	/**
	 * Hoehlen und Schluchten (Carver) aus den Vanilla-Biomen sind in Planwelten vorerst aus. Die Weltgenerierung wird neu geschrieben,
	 * eigene Hoehlen kommen in Phase 7. Der Schalter ist Vanillas Debug-Konstante, nur fuer unsere Noise Settings auf "an" gesetzt.
	 */
	@ModifyExpressionValue(method = "generateCarvers", at = @At(value = "FIELD", target = "Lnet/minecraft/SharedConstants;DEBUG_DISABLE_CARVERS:Z"))
	private boolean plannedworld$disableCarvers(boolean original) {
		return original || this.settings.is(PLANNED_SETTINGS) || this.settings.is(PLANNED_TALL_SETTINGS);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void plannedworld$usePlanFluidPicker(BiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings, CallbackInfo ci) {
		if (settings.is(PLANNED_SETTINGS)) {
			this.globalFluidPicker = Suppliers.memoize(() -> new PlanFluidPicker(settings.value().seaLevel(), settings.value().defaultFluid()));
			PlannedWorldMod.LOGGER.info("[spike] Fluid-Picker fuer plannedworld:overworld ersetzt");
		}
	}
}
