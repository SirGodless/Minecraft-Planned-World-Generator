package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.sirgodless.plannedworld.core.terrain.BiomeRules;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * Biom-Quelle, die das Biom pro Position aus dem Plan nimmt und das Klimarauschen ignoriert. Die Liste
 * im JSON muss alle Biome enthalten, die der Kern vergeben kann. Der Plan wird vom Generator angehaengt
 * ({@link #attach}), weil die Quelle aus JSON entsteht und Seed und Welt nicht kennt.
 */
public final class PlanBiomeSource extends BiomeSource implements BiomeResolver {

	public static final MapCodec<PlanBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Biome.CODEC.listOf().fieldOf("biomes").forGetter(s -> s.biomes)
	).apply(instance, PlanBiomeSource::new));

	private static final int CACHE_SIZE = 1024;

	/** Kleiner Zwischenspeicher je Thread: Minecraft fragt dieselbe Spalte fuer jede Hoehenstufe ab. */
	private static final class Cache {
		final long[] keys = new long[CACHE_SIZE];
		@SuppressWarnings("unchecked")
		final Holder<Biome>[] values = new Holder[CACHE_SIZE];
		PlanProvider.Entry owner;
	}

	private static final ThreadLocal<Cache> CACHES = ThreadLocal.withInitial(Cache::new);

	private final List<Holder<Biome>> biomes;
	private final Map<String, Holder<Biome>> byId = new HashMap<>();
	private final Holder<Biome> fallback;
	private volatile PlanProvider.Entry plan;

	public PlanBiomeSource(List<Holder<Biome>> biomes) {
		this.biomes = List.copyOf(biomes);
		for (Holder<Biome> b : this.biomes) {
			b.unwrapKey().ifPresent(k -> byId.put(k.identifier().toString(), b));
		}
		this.fallback = byId.getOrDefault("minecraft:plains", this.biomes.get(0));
	}

	/** Haengt den Plan an und prueft, dass die Biom-Liste alle noetigen Biome enthaelt. */
	public void attach(PlanProvider.Entry entry) {
		List<String> missing = new ArrayList<>();
		for (String id : BiomeRules.ALL) {
			if (!byId.containsKey(id)) {
				missing.add(id);
			}
		}
		if (!missing.isEmpty()) {
			throw new IllegalStateException("Die Biom-Liste der Welt-Voreinstellung enthaelt nicht alle noetigen Biome, es fehlen: " + missing);
		}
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
		// Das Klima wird bewusst nicht benutzt: Das Biom kommt aus dem Plan.
		return this;
	}

	@Override
	public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
		PlanProvider.Entry p = this.plan;
		if (p == null) {
			return fallback;
		}
		Cache cache = CACHES.get();
		if (cache.owner != p) {
			java.util.Arrays.fill(cache.values, null);
			cache.owner = p;
		}
		long key = ((long) quartX << 32) | (quartZ & 0xFFFFFFFFL);
		int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 54) & (CACHE_SIZE - 1);
		Holder<Biome> hit = cache.values[slot];
		if (hit != null && cache.keys[slot] == key) {
			return hit;
		}
		Holder<Biome> biome = byId.getOrDefault(p.sampler().biome(quartX * 4 + 2, quartZ * 4 + 2), fallback);
		cache.keys[slot] = key;
		cache.values[slot] = biome;
		return biome;
	}
}
