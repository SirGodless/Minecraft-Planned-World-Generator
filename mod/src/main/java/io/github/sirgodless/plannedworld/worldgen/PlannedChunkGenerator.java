package io.github.sirgodless.plannedworld.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jspecify.annotations.Nullable;

/**
 * Own chunk generator, without vanilla's noise generator, carvers, decoration and structures. The terrain
 * comes from the baked plan via the core ({@code TerrainBuilder}); the generator only knows the
 * mapping onto chunks (design doc, section 21).
 */
public final class PlannedChunkGenerator extends ChunkGenerator {

	public static final MapCodec<PlannedChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource),
			com.mojang.serialization.Codec.INT.fieldOf("min_y").forGetter(g -> g.minY),
			com.mojang.serialization.Codec.INT.fieldOf("height").forGetter(g -> g.height),
			com.mojang.serialization.Codec.INT.fieldOf("sea_level").forGetter(g -> g.seaLevel),
			com.mojang.serialization.Codec.INT.optionalFieldOf("world_size", 16384).forGetter(g -> g.worldSize)
	).apply(instance, instance.stable(PlannedChunkGenerator::new)));

	/** Sections made of a single block, built once and copied per use (the copy is cheap). */
	private static final PalettedContainer<BlockState>[] UNIFORM = newUniformArray();

	@SuppressWarnings("unchecked")
	private static PalettedContainer<BlockState>[] newUniformArray() {
		return new PalettedContainer[Blocks.NAMES.size()];
	}

	private final int minY;
	private final int height;
	private final int seaLevel;
	private final int worldSize;
	private volatile PlanProvider.Entry plan;

	public PlannedChunkGenerator(BiomeSource biomeSource, int minY, int height, int seaLevel, int worldSize) {
		super(biomeSource);
		this.minY = minY;
		this.height = height;
		this.seaLevel = seaLevel;
		this.worldSize = worldSize;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	/** Loads or bakes the plan. There are no structure sets: structures come from the plan later. */
	@Override
	public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structureSets, RandomState randomState, long levelSeed) {
		PlanProvider.Entry entry = PlanProvider.obtain(levelSeed, this.worldSize, new PlanDocument.Dimensions(this.minY, this.height, this.seaLevel));
		this.plan = entry;
		if (this.biomeSource instanceof PlanBiomeSource planBiomes) {
			planBiomes.attach(entry);
		}
		return ChunkGeneratorStructureState.createForFlat(randomState, levelSeed, this.getOrigin(randomState), this.biomeSource, Stream.<Holder<StructureSet>>empty());
	}

	/** Spawn area: Minecraft searches for the world spawn around this chunk. */
	@Override
	public ChunkPos getOrigin(RandomState randomState) {
		PlanProvider.Entry entry = this.plan;
		return entry == null ? ChunkPos.ZERO : new ChunkPos(entry.spawnChunkX(), entry.spawnChunkZ());
	}

	/** No vanilla decoration: trees, ores, flowers and so on come later as plan features. */
	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
	}

	/** The plan of this generator, or null before the world state was created. */
	public PlanProvider.Entry plan() {
		return this.plan;
	}

	private PlanProvider.Entry requirePlan() {
		PlanProvider.Entry entry = this.plan;
		if (entry == null) {
			throw new IllegalStateException("Chunk generator was queried before createState: no plan loaded");
		}
		return entry;
	}

	// ---- terrain ----

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(
			ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
			BiomeManager biomeManager, @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes) {
		PlanProvider.Entry entry = requirePlan();
		return CompletableFuture.supplyAsync(() -> {
			this.fill(entry, chunk);
			return chunk;
		}, Util.backgroundExecutor().forName("buildTerrain"));
	}

	private void fill(PlanProvider.Entry entry, ChunkAccess chunk) {
		ChunkPos cp = chunk.getPos();
		int baseX = cp.getMinBlockX();
		int baseZ = cp.getMinBlockZ();
		int chunkMinY = chunk.getMinY();
		int chunkEnd = chunk.getMaxY() + 1;
		Column[] cols = new Column[256];
		int solidLimit = Integer.MAX_VALUE;
		for (int dz = 0; dz < 16; dz++) {
			for (int dx = 0; dx < 16; dx++) {
				Column c = entry.sampler().column(baseX + dx, baseZ + dz);
				cols[dz * 16 + dx] = c;
				solidLimit = Math.min(solidLimit, entry.builder().deepLimit(c));
			}
		}

		// Sections above the lowest one that lie entirely in deep rock are filled at once.
		// The lowest section contains the bedrock layer and is always built on its own.
		LevelChunkSection[] sections = chunk.getSections();
		int firstOpen = 1;
		while (firstOpen < sections.length) {
			int sectionMinY = chunkMinY + firstOpen * 16;
			if (sectionMinY + 15 > solidLimit) {
				break;
			}
			sections[firstOpen] = new LevelChunkSection(uniform(sections[firstOpen], entry.builder().deepBlock(sectionMinY)).copy(), sections[firstOpen].getBiomes());
			firstOpen++;
		}

		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dz = 0; dz < 16; dz++) {
			for (int dx = 0; dx < 16; dx++) {
				Column c = cols[dz * 16 + dx];
				int x = baseX + dx;
				int z = baseZ + dz;
				io.github.sirgodless.plannedworld.core.terrain.ColumnSink sink = (sx, sz, y0, y1, block) -> {
					if (block == Blocks.AIR) {
						return; // new sections are already air
					}
					BlockState state = BlockPalette.state(block);
					for (int y = y0; y < y1; y++) {
						chunk.setBlockState(pos.set(sx, y, sz), state);
					}
				};
				entry.builder().emit(c, x, z, chunkMinY, Math.min(chunkMinY + 16, chunkEnd), sink);
				if (firstOpen < sections.length) {
					entry.builder().emit(c, x, z, chunkMinY + firstOpen * 16, chunkEnd, sink);
				}
			}
		}

		Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		for (int dz = 0; dz < 16; dz++) {
			for (int dx = 0; dx < 16; dx++) {
				Column c = cols[dz * 16 + dx];
				BlockState topState = BlockPalette.state(c.surface());
				oceanFloor.update(dx, c.top(), dz, topState);
				worldSurface.update(dx, c.top(), dz, topState);
				if (c.underwater()) {
					worldSurface.update(dx, c.water() - 1, dz, BlockPalette.state(Blocks.WATER));
				}
			}
		}
	}

	private static PalettedContainer<BlockState> uniform(LevelChunkSection template, int block) {
		PalettedContainer<BlockState> proto = UNIFORM[block];
		if (proto == null) {
			synchronized (UNIFORM) {
				proto = UNIFORM[block];
				if (proto == null) {
					PalettedContainer<BlockState> built = template.getStates().copy();
					BlockState state = BlockPalette.state(block);
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								built.set(x, y, z, state);
							}
						}
					}
					UNIFORM[block] = proto = built;
				}
			}
		}
		return proto;
	}

	// ---- queries without a chunk ----

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor accessor, RandomState randomState) {
		Column c = requirePlan().sampler().column(x, z);
		int result = c.top() + 1;
		if (type != Heightmap.Types.OCEAN_FLOOR && type != Heightmap.Types.OCEAN_FLOOR_WG && c.underwater()) {
			result = c.water();
		}
		return Math.min(Math.max(result, accessor.getMinY()), accessor.getMaxY() + 1);
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor accessor, RandomState randomState) {
		Column c = requirePlan().sampler().column(x, z);
		BlockState[] states = new BlockState[accessor.getHeight()];
		BlockState stone = BlockPalette.state(Blocks.STONE);
		BlockState water = BlockPalette.state(Blocks.WATER);
		BlockState air = BlockPalette.state(Blocks.AIR);
		for (int i = 0; i < states.length; i++) {
			int y = accessor.getMinY() + i;
			states[i] = y <= c.top() ? stone : (c.underwater() && y < c.water() ? water : air);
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
