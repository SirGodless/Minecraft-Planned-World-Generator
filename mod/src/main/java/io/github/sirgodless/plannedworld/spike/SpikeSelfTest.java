package io.github.sirgodless.plannedworld.spike;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.planner.HeightRaster;
import io.github.sirgodless.plannedworld.worldgen.PlanHolder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.state.BlockState;

/**
 * SPIKE-Hilfe, nur aktiv mit {@code -Pspike} (Systemeigenschaft {@code plannedworld.spike.selftest}).
 * Erzeugt Chunks, vergleicht die tatsaechliche Oberflaeche mit der Planhoehe und beendet den Server.
 * Wird vor dem ersten Release entfernt oder in echte GameTests umgebaut.
 *
 * <p>Gemessen wird zweimal: auf der Stufe TERRAIN (Dichte, Oberflaeche und Carver; in 26.x eine Stufe) und auf FULL.
 */
public final class SpikeSelfTest {

	private static final String PROPERTY = "plannedworld.spike.selftest";
	/** Chunks pro Seite, um den Ursprung herum. */
	private static final int CHUNK_RADIUS = 4;

	private SpikeSelfTest() {
	}

	public static void register() {
		if (!Boolean.getBoolean(PROPERTY)) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(SpikeSelfTest::run);
	}

	private record Stats(int columns, int within1, int within2, int worst, double mean) {
	}

	private static void run(MinecraftServer server) {
		try {
			ServerLevel level = server.overworld();
			PlannedWorldMod.LOGGER.info("[spike] Start: Welt-Hoehenbereich {}..{}", level.getMinY(), level.getMaxY());

			Stats terrain = measure(level, ChunkStatus.TERRAIN, "TERRAIN");
			PlannedWorldMod.LOGGER.info("[spike] TERRAIN (Dichte+Oberflaeche+Carver): Spalten={}, |d|<=1: {}, <=2: {}, schlimmste: {}, Mittel: {}",
					terrain.columns, terrain.within1, terrain.within2, terrain.worst, terrain.mean);

			Stats full = measure(level, ChunkStatus.FULL, "FULL");
			PlannedWorldMod.LOGGER.info("[spike] FULL (mit Features):                Spalten={}, |d|<=1: {}, <=2: {}, schlimmste: {}, Mittel: {}",
					full.columns, full.within1, full.within2, full.worst, full.mean);

			double share = terrain.within1 / (double) terrain.columns;
			PlannedWorldMod.LOGGER.info("[spike] ERGEBNIS: {} ({}% der Spalten auf TERRAIN innerhalb von 1 Block der Planhoehe)",
					share >= 0.97 ? "OK" : "ABWEICHUNG", Math.round(share * 1000) / 10.0);
		} catch (Throwable t) {
			PlannedWorldMod.LOGGER.error("[spike] Selbsttest fehlgeschlagen", t);
		} finally {
			server.halt(false);
		}
	}

	private static Stats measure(ServerLevel level, ChunkStatus status, String label) {
		HeightRaster raster = PlanHolder.raster();
		int minY = level.getMinY();
		int maxY = level.getMaxY();
		int columns = 0;
		int within1 = 0;
		int within2 = 0;
		int worst = 0;
		int outliersLogged = 0;
		long sumAbs = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int cx = -CHUNK_RADIUS; cx < CHUNK_RADIUS; cx++) {
			for (int cz = -CHUNK_RADIUS; cz < CHUNK_RADIUS; cz++) {
				ChunkAccess chunk = level.getChunk(cx, cz, status);
				for (int dx = 0; dx < 16; dx += 3) {
					for (int dz = 0; dz < 16; dz += 3) {
						int x = cx * 16 + dx;
						int z = cz * 16 + dz;
						// Gelaende = oberster feste Block, ohne Laub und Staemme (Features wie Baeume entstehen spaeter).
						// Fluessigkeiten und Pflanzen sind nicht fest und werden uebersprungen.
						int top = minY;
						BlockState topState = null;
						for (int y = maxY; y >= minY; y--) {
							pos.set(x, y, z);
							BlockState state = chunk.getBlockState(pos);
							if (state.isSolid() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) {
								top = y;
								topState = state;
								break;
							}
						}
						// Oberster fester Block y gilt bei Dichte > 0 unterhalb der Planhoehe h: erwartet ceil(h) - 1
						int expected = (int) Math.ceil(raster.sample(x, z)) - 1;
						int diff = Math.abs(top - expected);
						columns++;
						sumAbs += diff;
						worst = Math.max(worst, diff);
						if (diff > 2 && outliersLogged++ < 5) {
							PlannedWorldMod.LOGGER.info("[spike] {} Ausreisser bei ({}, {}): top={} ({}), erwartet={}, Planhoehe={}",
									label, x, z, top, topState, expected, raster.sample(x, z));
						}
						if (diff <= 1) {
							within1++;
						}
						if (diff <= 2) {
							within2++;
						}
					}
				}
			}
		}
		return new Stats(columns, within1, within2, worst, sumAbs / (double) columns);
	}
}
