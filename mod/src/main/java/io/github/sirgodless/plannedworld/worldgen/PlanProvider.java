package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.bake.BakeException;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.bake.BakeResult;
import io.github.sirgodless.plannedworld.core.bake.BakedPlan;
import io.github.sirgodless.plannedworld.core.bake.PlanBaker;
import io.github.sirgodless.plannedworld.core.document.DocumentText;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.terrain.Spawn;
import io.github.sirgodless.plannedworld.core.terrain.TerrainBuilder;
import io.github.sirgodless.plannedworld.core.terrain.TerrainSampler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Provides the plan of the running world: loads {@code <world>/plannedworld/plan} or bakes a
 * default document from the world seed there if there is none yet. An existing but corrupted plan is
 * never replaced silently; the world then does not start and the message names the cause.
 */
public final class PlanProvider {

	/** Everything the generator and biome source need. */
	public record Entry(BakedPlan plan, TerrainSampler sampler, TerrainBuilder builder, int spawnChunkX, int spawnChunkZ) {
	}

	private record Key(Path dir, long seed, int worldSize, PlanDocument.Dimensions dims) {
	}

	private static final Map<Key, Entry> CACHE = new ConcurrentHashMap<>();
	private static volatile Path worldDir;

	private PlanProvider() {
	}

	public static void setWorldDir(Path dir) {
		worldDir = dir.toAbsolutePath().normalize();
	}

	/** Closes all opened plans (server stopped). */
	public static synchronized void close() {
		for (Entry e : CACHE.values()) {
			e.plan().close();
		}
		CACHE.clear();
		worldDir = null;
	}

	public static ExtensionRegistry registry() {
		return ExtensionRegistry.of(List.of(new BaseExtension()));
	}

	public static Entry obtain(long levelSeed, int worldSize, PlanDocument.Dimensions dims) {
		Path root = worldDir;
		if (root == null) {
			// No server started (e.g. preview in the world selection screen): temporary plan, not kept
			try {
				root = Files.createTempDirectory("plannedworld-temp");
				root.toFile().deleteOnExit();
			} catch (IOException e) {
				throw new IllegalStateException("No world directory and no temporary folder possible: " + e.getMessage(), e);
			}
			PlannedWorldMod.LOGGER.warn("World directory unknown, the plan is only stored temporarily in {}", root);
		}
		Path dir = root.resolve("plannedworld").resolve("plan");
		Key key = new Key(dir, levelSeed, worldSize, dims);
		return CACHE.computeIfAbsent(key, k -> load(k));
	}

	private static Entry load(Key key) {
		PlanBaker.cleanup(key.dir());
		ExtensionRegistry reg = registry();
		BakedPlan plan;
		if (Files.exists(key.dir().resolve("manifest.bin"))) {
			plan = open(key, reg);
		} else {
			plan = bakeDefault(key, reg);
		}
		PlanDocument doc = plan.document();
		if (doc.worldSize() != key.worldSize()) {
			PlannedWorldMod.LOGGER.warn("World size in the generator ({}) differs from the plan ({}), the plan applies", key.worldSize(), doc.worldSize());
		}
		if (!doc.dimensions().equals(key.dims())) {
			PlannedWorldMod.LOGGER.warn("Heights in the plan {} differ from the generator {}, the generator applies (dimension type)", doc.dimensions(), key.dims());
		}
		TerrainSampler sampler = new TerrainSampler(plan, doc.seed(), key.dims());
		TerrainBuilder builder = new TerrainBuilder(sampler, key.dims());
		int radius = (int) Math.min(16384, Math.max(64, doc.worldSize() / 2 - 64));
		int[] spawn = Spawn.find(sampler, radius);
		PlannedWorldMod.LOGGER.info("Plan ready: world {} blocks, seed {}, document checksum {}, spawn at {}, {}",
				doc.worldSize(), doc.seed(), plan.documentChecksum().substring(0, 12), spawn[0], spawn[1]);
		return new Entry(plan, sampler, builder, Math.floorDiv(spawn[0], 16), Math.floorDiv(spawn[1], 16));
	}

	private static BakedPlan open(Key key, ExtensionRegistry reg) {
		try {
			BakedPlan plan = BakedPlan.open(key.dir(), 192);
			try {
				reg.requireExtensions(plan.document());
			} catch (RuntimeException e) {
				plan.close();
				throw e;
			}
			return plan;
		} catch (BakeException e) {
			PlannedWorldMod.LOGGER.error("The baked plan in {} is not readable: {} {}. It was not changed. Check it or remove the folder to bake again.",
					key.dir(), e.text().key(), e.text().args());
			throw new IllegalStateException("Plan not readable (" + key.dir() + "): " + e.text().key() + " " + e.text().args(), e);
		}
	}

	/**
	 * Document for the first bake: {@code <world>/plannedworld/plan.txt} if present (developer tool until
	 * the editor, see design doc section 29), otherwise an empty default document. Errors in the text abort the start
	 * with a line number and never silently fall back to the default.
	 */
	private static PlanDocument documentFromText(Key key, ExtensionRegistry reg) {
		Path text = key.dir().resolveSibling("plan.txt");
		PlanDocument empty = PlanDocument.empty(key.worldSize(), key.seed()).withDimensions(key.dims()).withExtensions(reg.extensions());
		if (!Files.isRegularFile(text)) {
			PlannedWorldMod.LOGGER.info("No plan.txt found at {} (the file name must be exactly plan.txt, not plan.txt.txt), the random mode applies: the seed creates the plan", text);
			return empty.withRandom(true);
		}
		try {
			String content = Files.readString(text);
			PlanDocument doc = DocumentText.parse(content, key.seed(), reg);
			boolean hasWorldLine = content.lines().anyMatch(l -> l.strip().startsWith("world"));
			if (!hasWorldLine) {
				doc = new PlanDocument(key.worldSize(), key.seed(), key.dims(), doc.extensions(), doc.blocked(), doc.random(), doc.features(), doc.unknown());
			}
			if (doc.extensions().isEmpty()) {
				doc = doc.withExtensions(reg.extensions());
			}
			PlannedWorldMod.LOGGER.info("Plan read from {}: {} features, random mode {}", text, doc.features().size(), doc.random() ? "on" : "off (add the line 'random on' to let the seed add features)");
			return doc;
		} catch (IOException | RuntimeException e) {
			PlannedWorldMod.LOGGER.error("plan.txt ({}) is not readable: {}", text, e.getMessage());
			throw new IllegalStateException("plan.txt is not readable (" + text + "): " + e.getMessage(), e);
		}
	}

	private static BakedPlan bakeDefault(Key key, ExtensionRegistry reg) {
		PlanDocument doc = documentFromText(key, reg);
		int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
		long start = System.nanoTime();
		PlannedWorldMod.LOGGER.info("No baked plan in {}, baking plan (world {} blocks, seed {})", key.dir(), doc.worldSize(), doc.seed());
		BakeOptions opts = BakeOptions.defaults(threads).withProgress(
				(step, f) -> PlannedWorldMod.LOGGER.info("Baking: {} {}%", step, Math.round(f * 100)));
		try {
			BakeResult res = PlanBaker.bake(doc, reg, key.dir(), opts);
			for (Message m : res.messages()) {
				PlannedWorldMod.LOGGER.warn("Plan message [{}] feature {} ({}): {} {}", m.severity(), m.featureId(), m.source(), m.text().key(),
						m.text().args());
			}
			PlannedWorldMod.LOGGER.info("Baking finished in {} ms, field checksum {}", (System.nanoTime() - start) / 1_000_000L, res.fieldsChecksum().substring(0, 12));
		} catch (BakeException e) {
			PlannedWorldMod.LOGGER.error("Baking failed: {} {}", e.text().key(), e.text().args());
			throw new IllegalStateException("Plan could not be baked: " + e.text().key() + " " + e.text().args(), e);
		}
		BakedPlan plan = open(key, reg);
		if (plan.document().random()) {
			exportGenerated(key, plan.document());
		}
		return plan;
	}

	/**
	 * Writes the document with the generated features next to {@code plan.txt} for inspection. It is only an output: it is
	 * never read, hand-placed features belong into {@code plan.txt}.
	 */
	private static void exportGenerated(Key key, PlanDocument doc) {
		Path file = key.dir().resolveSibling("generated.txt");
		try {
			Files.writeString(file, "# Output of the random mode, for inspection only. Never read. Put your own features into plan.txt.\n" + DocumentText.export(doc));
			PlannedWorldMod.LOGGER.info("Generated plan written to {}", file);
		} catch (IOException | RuntimeException e) {
			PlannedWorldMod.LOGGER.warn("The generated plan could not be written to {}: {}", file, e.getMessage());
		}
	}
}
