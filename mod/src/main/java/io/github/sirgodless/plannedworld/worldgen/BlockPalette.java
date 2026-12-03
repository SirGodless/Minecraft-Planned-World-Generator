package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.core.terrain.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/** Bildet die Palette des Kerns auf Minecraft-Bloecke ab. Nur Vanilla-Bloecke. */
final class BlockPalette {

	static final BlockState[] STATES = new BlockState[Blocks.NAMES.size()];

	static {
		for (int i = 0; i < STATES.length; i++) {
			Identifier id = Identifier.parse(Blocks.NAMES.get(i));
			STATES[i] = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
		}
	}

	private BlockPalette() {
	}

	static BlockState state(int block) {
		return STATES[block];
	}
}
