package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/** Eigener Placement-Typ: Ein Chunk ist Strukturchunk, wenn der Plan dort einen Siedlungsplatz hat. */
public record PlanNodesPlacement() implements StructurePlacement {

	public static final MapCodec<PlanNodesPlacement> CODEC = MapCodec.unit(PlanNodesPlacement::new);

	@Override
	public boolean isStructureChunk(ChunkGeneratorStructureState state, int sourceX, int sourceZ) {
		PlanHolder.Entry entry = PlanHolder.forSeed(state.getLevelSeed());
		return entry != null && entry.settlementChunks().contains(PlanHolder.pack(sourceX, sourceZ));
	}

	@Override
	public MapCodec<? extends StructurePlacement> codec() {
		return CODEC;
	}
}
