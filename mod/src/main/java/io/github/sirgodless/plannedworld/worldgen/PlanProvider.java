package io.github.sirgodless.plannedworld.worldgen;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.BakeException;
import io.github.sirgodless.plannedworld.core.BakeOptions;
import io.github.sirgodless.plannedworld.core.BakeResult;
import io.github.sirgodless.plannedworld.core.BakedPlan;
import io.github.sirgodless.plannedworld.core.DocumentText;
import io.github.sirgodless.plannedworld.core.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.PlanBaker;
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
 * Stellt den Plan der laufenden Welt bereit: laedt {@code <Welt>/plannedworld/plan} oder backt dort ein
 * Standard-Dokument aus dem Welt-Seed, wenn es noch keins gibt. Ein vorhandener, aber beschaedigter Plan wird
 * nie stillschweigend ersetzt, die Welt startet dann nicht und die Meldung nennt die Ursache.
 */
public final class PlanProvider {

	/** Alles, was Generator und Biom-Quelle brauchen. */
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

	/** Schliesst alle geoeffneten Plaene (Server gestoppt). */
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
			// Kein Server gestartet (z. B. Vorschau im Weltauswahl-Bildschirm): temporaerer Plan, wird nicht aufbewahrt
			try {
				root = Files.createTempDirectory("plannedworld-temp");
				root.toFile().deleteOnExit();
			} catch (IOException e) {
				throw new IllegalStateException("Kein Weltverzeichnis und kein temporaerer Ordner moeglich: " + e.getMessage(), e);
			}
			PlannedWorldMod.LOGGER.warn("Weltverzeichnis unbekannt, der Plan wird nur voruebergehend in {} abgelegt", root);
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
			PlannedWorldMod.LOGGER.warn("Weltgroesse im Generator ({}) weicht vom Plan ab ({}), der Plan gilt", key.worldSize(), doc.worldSize());
		}
		if (!doc.dimensions().equals(key.dims())) {
			PlannedWorldMod.LOGGER.warn("Hoehen im Plan {} weichen vom Generator {} ab, der Generator gilt (Dimensionstyp)", doc.dimensions(), key.dims());
		}
		TerrainSampler sampler = new TerrainSampler(plan, doc.seed(), key.dims());
		TerrainBuilder builder = new TerrainBuilder(sampler, key.dims());
		int radius = (int) Math.min(16384, Math.max(64, doc.worldSize() / 2 - 64));
		int[] spawn = Spawn.find(sampler, radius);
		PlannedWorldMod.LOGGER.info("Plan bereit: Welt {} Bloecke, Seed {}, Dokument-Pruefsumme {}, Spawn bei {}, {}",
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
			PlannedWorldMod.LOGGER.error("Der gebackene Plan in {} ist nicht lesbar: {} {}. Er wurde nicht veraendert. Pruefen oder den Ordner entfernen, um neu zu backen.",
					key.dir(), e.text().key(), e.text().args());
			throw new IllegalStateException("Plan nicht lesbar (" + key.dir() + "): " + e.text().key() + " " + e.text().args(), e);
		}
	}

	/**
	 * Dokument fuer den ersten Bake: {@code <Welt>/plannedworld/plan.txt}, falls vorhanden (Entwicklerwerkzeug bis
	 * zum Editor, siehe Entwurf Abschnitt 29), sonst ein leeres Standard-Dokument. Fehler im Text brechen den Start
	 * mit Zeilennummer ab und nehmen nie stillschweigend den Standard.
	 */
	private static PlanDocument documentFromText(Key key, ExtensionRegistry reg) {
		Path text = key.dir().resolveSibling("plan.txt");
		PlanDocument empty = PlanDocument.empty(key.worldSize(), key.seed()).withDimensions(key.dims()).withExtensions(reg.extensions());
		if (!Files.isRegularFile(text)) {
			PlannedWorldMod.LOGGER.info("Keine plan.txt unter {} gefunden (Dateiname exakt plan.txt, nicht plan.txt.txt), es gilt der Standard-Plan", text);
			return empty;
		}
		try {
			String content = Files.readString(text);
			PlanDocument doc = DocumentText.parse(content, key.seed(), reg);
			boolean hasWorldLine = content.lines().anyMatch(l -> l.strip().startsWith("world"));
			if (!hasWorldLine) {
				doc = new PlanDocument(key.worldSize(), key.seed(), key.dims(), doc.extensions(), doc.blocked(), doc.features(), doc.unknown());
			}
			if (doc.extensions().isEmpty()) {
				doc = doc.withExtensions(reg.extensions());
			}
			PlannedWorldMod.LOGGER.info("Plan aus {} gelesen: {} Features", text, doc.features().size());
			return doc;
		} catch (IOException | RuntimeException e) {
			PlannedWorldMod.LOGGER.error("plan.txt ({}) nicht lesbar: {}", text, e.getMessage());
			throw new IllegalStateException("plan.txt nicht lesbar (" + text + "): " + e.getMessage(), e);
		}
	}

	private static BakedPlan bakeDefault(Key key, ExtensionRegistry reg) {
		PlanDocument doc = documentFromText(key, reg);
		int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
		long start = System.nanoTime();
		PlannedWorldMod.LOGGER.info("Kein gebackener Plan in {}, backe Plan (Welt {} Bloecke, Seed {})", key.dir(), doc.worldSize(), doc.seed());
		BakeOptions opts = BakeOptions.defaults(threads).withProgress(
				(step, f) -> PlannedWorldMod.LOGGER.info("Backen: {} {}%", step, Math.round(f * 100)));
		try {
			BakeResult res = PlanBaker.bake(doc, reg, key.dir(), opts);
			for (Message m : res.messages()) {
				PlannedWorldMod.LOGGER.warn("Plan-Meldung ({}): {} {}", m.source(), m.text().key(), m.text().args());
			}
			PlannedWorldMod.LOGGER.info("Backen fertig in {} ms, Feld-Pruefsumme {}", (System.nanoTime() - start) / 1_000_000L, res.fieldsChecksum().substring(0, 12));
		} catch (BakeException e) {
			PlannedWorldMod.LOGGER.error("Backen fehlgeschlagen: {} {}", e.text().key(), e.text().args());
			throw new IllegalStateException("Plan konnte nicht gebacken werden: " + e.text().key() + " " + e.text().args(), e);
		}
		return open(key, reg);
	}
}
