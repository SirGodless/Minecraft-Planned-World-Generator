package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.MapCodec;
import io.github.sirgodless.plannedworld.spike.SpikeSettlementPlan;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/** SPIKE 4: Eigener Placement-Typ. Ein Chunk ist Strukturchunk, wenn der Plan dort einen Siedlungsknoten hat. */
public record PlanNodesPlacement() implements StructurePlacement {

	public static final MapCodec<PlanNodesPlacement> CODEC = MapCodec.unit(PlanNodesPlacement::new);

	@Override
	public boolean isStructureChunk(ChunkGeneratorStructureState state, int sourceX, int sourceZ) {
		return SpikeSettlementPlan.hasNodeInChunk(sourceX, sourceZ);
	}

	@Override
	public MapCodec<? extends StructurePlacement> codec() {
		return CODEC;
	}
}
