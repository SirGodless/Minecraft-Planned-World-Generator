package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * Biom-Quelle, die das Biom pro Position aus dem Plan nimmt und das Klimarauschen ignoriert.
 * Die Biome sind Vanilla-Biome. Die Liste im JSON muss alle IDs enthalten, die der Planer vergeben kann, dazu die Flussbiome.
 *
 * <p>Der Plan wird erst vom Generator angehaengt ({@link #attach}), weil die Biom-Quelle aus JSON entsteht und den Seed nicht kennt.
 */
public final class PlanBiomeSource extends BiomeSource implements BiomeResolver {

	public static final MapCodec<PlanBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Biome.CODEC.listOf().fieldOf("biomes").forGetter(s -> s.biomes)
	).apply(instance, PlanBiomeSource::new));

	private static final String TEST_MEADOW = "plannedworld:test_meadow";
	private static final String RIVER = "minecraft:river";
	private static final String FROZEN_RIVER = "minecraft:frozen_river";

	private final List<Holder<Biome>> biomes;
	private final Map<String, Holder<Biome>> byId = new HashMap<>();
	private final Holder<Biome> fallback;
	private volatile PlanHolder.Entry plan;

	public PlanBiomeSource(List<Holder<Biome>> biomes) {
		this.biomes = List.copyOf(biomes);
		for (Holder<Biome> b : this.biomes) {
			b.unwrapKey().ifPresent(k -> byId.put(k.identifier().toString(), b));
		}
		this.fallback = byId.getOrDefault("minecraft:plains", this.biomes.get(0));
	}

	/** Hier zeigt die Biom-Quelle auf den Plan der Welt. */
	public void attach(PlanHolder.Entry entry) {
		this.plan = entry;
	}

	@Override
	protected MapCodec<? extends BiomeSource> codec() {
		return CODEC;
	}

	@Override
	protected Stream<Holder<Biome>> collectPossibleBiomes() {
		return biomes.stream();
	}

	@Override
	public BiomeResolver createResolver(Climate.Sampler sampler) {
		// Das Klima (sampler) wird bewusst nicht benutzt: Das Biom kommt aus dem Plan.
		return this;
	}

	@Override
	public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
		PlanHolder.Entry p = this.plan;
		if (p == null) {
			return fallback;
		}
		double px = quartX * 4 + 2 + p.offset();
		double pz = quartZ * 4 + 2 + p.offset();
		String id = p.plan().biomeAt(px, pz);
		int[] column = new int[3];
		p.sampler().sample(px, pz, column);
		if (column[2] == 1 && column[1] != io.github.sirgodless.plannedworld.planner.ColumnSampler.NO_WATER) {
			id = id.contains("snowy") || id.contains("frozen") ? FROZEN_RIVER : RIVER;
		}
		// Meilenstein 0 (Test): Ebenen werden durch ein eigenes Datenpaket-Biom ersetzt.
		if ("minecraft:plains".equals(id) && byId.containsKey(TEST_MEADOW)) {
			return byId.get(TEST_MEADOW);
		}
		return byId.getOrDefault(id, fallback);
	}
}
