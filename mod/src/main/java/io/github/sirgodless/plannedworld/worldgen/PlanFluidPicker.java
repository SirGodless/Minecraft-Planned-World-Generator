package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.spike.SpikeWaterPlan;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Aquifer;

/**
 * SPIKE 3: Ersetzt Vanillas festen Fluid-Picker. Der Wasserstand kommt pro Spalte aus dem Plan.
 * Unterhalb von y=-54 bleibt es wie in Vanilla bei Lava.
 */
public final class PlanFluidPicker implements Aquifer.FluidPicker {

	private static final Aquifer.FluidStatus LAVA = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
	private static final Aquifer.FluidStatus EMPTY = new Aquifer.FluidStatus(DimensionType.MIN_Y * 2, Blocks.AIR.defaultBlockState());

	private final int seaLevel;
	private final BlockState fluid;

	public PlanFluidPicker(int seaLevel, BlockState fluid) {
		this.seaLevel = seaLevel;
		this.fluid = fluid;
	}

	@Override
	public Aquifer.FluidStatus computeFluid(int blockX, int blockY, int blockZ) {
		if (blockY < Math.min(-54, seaLevel)) {
			return LAVA;
		}
		int level = SpikeWaterPlan.waterLevelAt(blockX, blockZ, seaLevel);
		return level == SpikeWaterPlan.NO_WATER ? EMPTY : new Aquifer.FluidStatus(level, fluid);
	}
}
