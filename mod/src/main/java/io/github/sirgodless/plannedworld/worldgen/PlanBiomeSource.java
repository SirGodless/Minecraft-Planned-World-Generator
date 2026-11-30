package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.sirgodless.plannedworld.spike.SpikeBiomePlan;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * SPIKE 2: Biom-Quelle, die das Biom pro Position aus dem Plan bestimmt und das Klimarauschen ignoriert.
 * Die Biome selbst sind Vanilla-Biome, sie werden per ID im JSON angegeben.
 */
public final class PlanBiomeSource extends BiomeSource implements BiomeResolver {

	public static final MapCodec<PlanBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Biome.CODEC.fieldOf("ocean").forGetter(s -> s.ocean),
			Biome.CODEC.fieldOf("river").forGetter(s -> s.river),
			Biome.CODEC.fieldOf("swamp").forGetter(s -> s.swamp),
			Biome.CODEC.fieldOf("desert").forGetter(s -> s.desert),
			Biome.CODEC.fieldOf("plains").forGetter(s -> s.plains)
	).apply(instance, PlanBiomeSource::new));

	private final Holder<Biome> ocean;
	private final Holder<Biome> river;
	private final Holder<Biome> swamp;
	private final Holder<Biome> desert;
	private final Holder<Biome> plains;

	public PlanBiomeSource(Holder<Biome> ocean, Holder<Biome> river, Holder<Biome> swamp, Holder<Biome> desert, Holder<Biome> plains) {
		this.ocean = ocean;
		this.river = river;
		this.swamp = swamp;
		this.desert = desert;
		this.plains = plains;
	}

	@Override
	protected MapCodec<? extends BiomeSource> codec() {
		return CODEC;
	}

	@Override
	protected Stream<Holder<Biome>> collectPossibleBiomes() {
		return Stream.of(ocean, river, swamp, desert, plains);
	}

	@Override
	public BiomeResolver createResolver(Climate.Sampler sampler) {
		// Das Klima (sampler) wird bewusst nicht benutzt: Das Biom kommt aus dem Plan.
		return this;
	}

	@Override
	public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
		return switch (SpikeBiomePlan.categoryForQuart(quartX, quartZ)) {
			case OCEAN -> ocean;
			case RIVER -> river;
			case SWAMP -> swamp;
			case DESERT -> desert;
			case PLAINS -> plains;
		};
	}
}
