package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.sirgodless.plannedworld.planner.HeightRaster;
import io.github.sirgodless.plannedworld.spike.SpikeWaterPlan;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jspecify.annotations.Nullable;

/**
 * Eigener Chunk-Generator, ohne Vanillas Noise-Generator. Das Gelaende kommt direkt aus dem Plan,
 * Wasser pro Spalte aus dem Wasserplan. Es gibt keine Dichtefunktion, keine Aquifere und keine Carver.
 *
 * <p>Platzhalter fuer die Spikes: Plan, Wasserplan und Oberflaechenregeln sind noch Testdaten und einfache Regeln.
 */
public final class PlannedChunkGenerator extends ChunkGenerator {

	public static final MapCodec<PlannedChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource),
			Codec.INT.fieldOf("min_y").forGetter(g -> g.minY),
			Codec.INT.fieldOf("height").forGetter(g -> g.height),
			Codec.INT.fieldOf("sea_level").forGetter(g -> g.seaLevel)
	).apply(instance, instance.stable(PlannedChunkGenerator::new)));

	private static final ResourceKey<StructureSet> VANILLA_VILLAGES = ResourceKey.create(
			Registries.STRUCTURE_SET, Identifier.withDefaultNamespace("villages"));

	private static final BlockState STONE = Blocks.STONE.defaultBlockState();
	private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
	private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
	private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
	private static final BlockState SAND = Blocks.SAND.defaultBlockState();
	private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
	private static final BlockState WATER = Blocks.WATER.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	/** Abschnitt aus lauter Stein, einmal gebaut und pro Verwendung kopiert (Kopie ist billig). */
	private static volatile PalettedContainer<BlockState> stoneSection;

	private final int minY;
	private final int height;
	private final int seaLevel;

	public PlannedChunkGenerator(BiomeSource biomeSource, int minY, int height, int seaLevel) {
		super(biomeSource);
		this.minY = minY;
		this.height = height;
		this.seaLevel = seaLevel;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Alle Vanilla-Struktursets ausser den zufaelligen Dorfern. Die Doerfer kommen aus unserem Set {@code plannedworld:villages}. */
	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structureSets, RandomState randomState, long levelSeed) {
		Stream<Holder<StructureSet>> sets = structureSets.listElements()
				.map(e -> (Holder<StructureSet>) e)
				.filter(holder -> !holder.is(VANILLA_VILLAGES));
		return ChunkGeneratorStructureState.createForFlat(randomState, levelSeed, this.getOrigin(randomState), this.biomeSource, sets);
	}

	// ---- Plan-Abfragen (Spike: Testdaten) ----

	private HeightRaster raster() {
		return PlanHolder.raster();
	}

	/** Oberster fester Block der Spalte. */
	private int solidTop(int x, int z) {
		int top = (int) Math.ceil(raster().sample(x, z)) - 1;
		return Math.min(Math.max(top, this.minY + 1), this.minY + this.height - 2);
	}

	/** Wasserstand der Spalte: Wasser fuellt alle Bloecke mit y kleiner als dieser Wert. */
	private int waterLevel(int x, int z) {
		return SpikeWaterPlan.waterLevelAt(x, z, this.seaLevel);
	}

	// ---- Gelaende ----

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(
			ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
			BiomeManager biomeManager, @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes) {
		return CompletableFuture.supplyAsync(() -> {
			this.fill(chunk);
			return chunk;
		}, Util.backgroundExecutor().forName("buildTerrain"));
	}

	private void fill(ChunkAccess chunk) {
		ChunkPos cp = chunk.getPos();
		int baseX = cp.getMinBlockX();
		int baseZ = cp.getMinBlockZ();
		int chunkMinY = chunk.getMinY();
		int[] top = new int[256];
		int[] water = new int[256];
		int lowestTop = Integer.MAX_VALUE;
		for (int dz = 0; dz < 16; dz++) {
			for (int dx = 0; dx < 16; dx++) {
				int i = dz * 16 + dx;
				top[i] = solidTop(baseX + dx, baseZ + dz);
				water[i] = waterLevel(baseX + dx, baseZ + dz);
				lowestTop = Math.min(lowestTop, top[i]);
			}
		}

		// Abschnitte, die ganz unter dem tiefsten Gelaende (mit Platz fuer die Oberflaechenschicht) liegen, werden auf einmal mit Stein gefuellt.
		int solidLimit = lowestTop - 6;
		int firstUnfilledY = chunkMinY;
		LevelChunkSection[] sections = chunk.getSections();
		PalettedContainer<BlockState> proto = stoneProto(sections[0]);
		for (int s = 0; s < sections.length; s++) {
			int sectionMinY = chunkMinY + s * 16;
			if (sectionMinY + 15 <= solidLimit) {
				sections[s] = new LevelChunkSection(proto.copy(), sections[s].getBiomes());
				firstUnfilledY = sectionMinY + 16;
			} else {
				break;
			}
		}

		Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dz = 0; dz < 16; dz++) {
			for (int dx = 0; dx < 16; dx++) {
				int i = dz * 16 + dx;
				int x = baseX + dx;
				int z = baseZ + dz;
				int columnTop = top[i];
				int columnWater = water[i];
				boolean underwater = columnWater - 1 > columnTop;
				Holder<Biome> biome = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(columnTop), QuartPos.fromBlock(z));
				BlockState topLayer;
				BlockState filler;
				if (biome.is(Biomes.DESERT)) {
					topLayer = SAND;
					filler = SAND;
				} else if (underwater) {
					topLayer = biome.is(Biomes.RIVER) ? GRAVEL : SAND;
					filler = topLayer;
				} else {
					topLayer = GRASS;
					filler = DIRT;
				}
				for (int y = firstUnfilledY; y <= columnTop; y++) {
					BlockState state = y == chunkMinY ? BEDROCK : (y == columnTop ? topLayer : (y >= columnTop - 3 ? filler : STONE));
					chunk.setBlockState(pos.set(x, y, z), state);
				}
				if (firstUnfilledY > chunkMinY) {
					chunk.setBlockState(pos.set(x, chunkMinY, z), BEDROCK);
				}
				BlockState topState = columnTop == chunkMinY ? BEDROCK : topLayer;
				oceanFloor.update(dx, columnTop, dz, topState);
				worldSurface.update(dx, columnTop, dz, topState);
				if (underwater) {
					for (int y = columnTop + 1; y < columnWater; y++) {
						chunk.setBlockState(pos.set(x, y, z), WATER);
					}
					worldSurface.update(dx, columnWater - 1, dz, WATER);
				}
			}
		}
	}

	private static PalettedContainer<BlockState> stoneProto(LevelChunkSection template) {
		PalettedContainer<BlockState> proto = stoneSection;
		if (proto == null) {
			synchronized (PlannedChunkGenerator.class) {
				proto = stoneSection;
				if (proto == null) {
					PalettedContainer<BlockState> built = template.getStates().copy();
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								built.set(x, y, z, STONE);
							}
						}
					}
					stoneSection = proto = built;
				}
			}
		}
		return proto;
	}

	// ---- Abfragen ohne Chunk ----

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor accessor, RandomState randomState) {
		int top = solidTop(x, z);
		int result = top + 1;
		if (type != Heightmap.Types.OCEAN_FLOOR && type != Heightmap.Types.OCEAN_FLOOR_WG) {
			int level = waterLevel(x, z);
			if (level - 1 > top) {
				result = level;
			}
		}
		return Math.min(Math.max(result, accessor.getMinY()), accessor.getMaxY() + 1);
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor accessor, RandomState randomState) {
		int top = solidTop(x, z);
		int level = waterLevel(x, z);
		BlockState[] states = new BlockState[accessor.getHeight()];
		for (int i = 0; i < states.length; i++) {
			int y = accessor.getMinY() + i;
			states[i] = y <= top ? STONE : (y < level ? WATER : AIR);
		}
		return new NoiseColumn(accessor.getMinY(), states);
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
		ChunkPos center = region.getCenter();
		BlockPos sourcePos = center.getWorldPosition().atY(region.getMaxY());
		WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
		random.setDecorationSeed(region.getSeed(), center.getMinBlockX(), center.getMinBlockZ());
		NaturalSpawner.spawnMobsForChunkGeneration(region, sourcePos, center, random);
	}

	@Override
	public int getGenDepth() {
		return this.height;
	}

	@Override
	public int getSeaLevel() {
		return this.seaLevel;
	}

	@Override
	public int getMinY() {
		return this.minY;
	}

	@Override
	public void addDebugScreenInfo(List<String> result, RandomState randomState, BlockPos feetPos, SamplerContext samplerContext) {
	}
}
