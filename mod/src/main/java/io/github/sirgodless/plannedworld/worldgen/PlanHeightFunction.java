package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.sirgodless.plannedworld.planner.HeightRaster;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * SPIKE 1: Liest die Zielhoehe (in Bloecken) aus dem Plan. Reine 2D-Funktion, haengt nur von X und Z ab.
 *
 * <p>Nutzung im JSON: {@code {"type": "plannedworld:plan_height", "offset": 0.0}}.
 */
public record PlanHeightFunction(float offset) implements DensityFunction {

	private static final java.util.concurrent.atomic.AtomicBoolean FIRST_COMPILE = new java.util.concurrent.atomic.AtomicBoolean();

	public static final MapCodec<PlanHeightFunction> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.FLOAT.optionalFieldOf("offset", 0f).forGetter(PlanHeightFunction::offset)
	).apply(instance, PlanHeightFunction::new));

	@Override
	public DensitySampler compileSampler(CompileContext context) {
		// Der Plan wird beim Kompilieren einmal geholt. Danach liest der Sampler nur noch.
		if (FIRST_COMPILE.compareAndSet(false, true)) {
			io.github.sirgodless.plannedworld.PlannedWorldMod.LOGGER.info("[spike] compileSampler erstmals aufgerufen (Thread {})", Thread.currentThread().getName());
		}
		return new Sampler(PlanHolder.raster(), offset);
	}

	@Override
	public DensityFunction rewriteChildren(DfRewriteRule rule) {
		return this;
	}

	@Override
	public Interval range() {
		HeightRaster raster = PlanHolder.raster();
		return Interval.of(raster.minValue() + offset, raster.maxValue() + offset);
	}

	@Override
	public int domainAxes() {
		return DensityFunction.AXIS_X | DensityFunction.AXIS_Z;
	}

	@Override
	public MapCodec<PlanHeightFunction> codec() {
		return CODEC;
	}

	private record Sampler(HeightRaster raster, float offset) implements DensitySampler {

		@Override
		public void sampleVolume(SamplerContext context, DensityBuffer buffer, DensityVolume volume) {
			DensitySampler.sampleVolumeNaive(context, buffer, volume, this);
		}

		@Override
		public float sampleValue(SamplerContext context, int x, int y, int z) {
			return raster.sample(x, z) + offset;
		}
	}
}
