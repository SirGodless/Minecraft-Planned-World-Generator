package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.DocumentFormatException;
import io.github.sirgodless.plannedworld.core.document.PlanValidationException;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.registry.MissingExtensionException;
import io.github.sirgodless.plannedworld.core.resolve.ResolvedFile;
import io.github.sirgodless.plannedworld.core.run.Generation;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import io.github.sirgodless.plannedworld.core.util.Bin;
import io.github.sirgodless.plannedworld.core.util.Crc;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

/**
 * Bakes a plan document into fields on disk (design doc, section 12). Safe against abort: everything
 * is created in a sibling folder {@code <name>.baking} and replaces the target folder only at the end in one
 * step. On error, abort or lack of memory the sibling folder is deleted, an existing
 * baked plan stays unchanged.
 *
 * <p>The fields are created in memory (tiles, on demand); worlds that are too large are rejected beforehand with a
 * message. Streaming bake for very large worlds comes with the editor milestone.
 */
public final class PlanBaker {

	static final String MANIFEST = "manifest.bin";
	static final String DOCUMENT = "document.pwpd";
	static final String RESOLVED = ResolvedFile.FILE;
	static final String FIELDS_DIR = "fields";
	static final String SUFFIX_TEMP = ".baking";
	static final String SUFFIX_OLD = ".old";
	static final String BAKER_VERSION = "1";

	private PlanBaker() {
	}

	/**
	 * Estimates the requirement from world size, fields and area of the feature bounds, without computing anything.
	 * Sparse fields only count the area of the bounds, rounded up to the tile size.
	 */
	public static BakeEstimate estimate(PlanDocument doc, ExtensionRegistry reg) {
		long worldCells = 0;
		long sparseFields = 0;
		long cells = 0;
		long withPyramid = 0;
		long overhead = 0;
		for (FieldDef def : reg.fields()) {
			long side = (doc.worldSize() + def.cellBlocks() - 1) / def.cellBlocks();
			if (def.sparse()) {
				sparseFields++;
			} else {
				cells += side * side;
				long raw = side * side * 4;
				withPyramid += raw + raw / 3 + 1;
				overhead += (long) FieldDef.DENSE_TILE * FieldDef.DENSE_TILE * 8; // tiles at the edge
				worldCells += side * side;
			}
		}
		if (sparseFields > 0) {
			long area = featureArea(doc, reg);
			// one tile of margin per side, and never more than the whole world
			long cellsPerFine = Math.min(doc.worldSize() * doc.worldSize(), area);
			long tile = FieldDef.SPARSE_TILE;
			long rounded = cellsPerFine + (long) (4 * Math.sqrt((double) cellsPerFine) * tile) + 4 * tile * tile;
			rounded = Math.min(rounded, doc.worldSize() * doc.worldSize() + 4 * tile * tile);
			cells += rounded * sparseFields;
			withPyramid += rounded * sparseFields * 4;
		}
		return new BakeEstimate(doc.worldSize(), reg.fields().size(), cells, withPyramid + overhead, withPyramid);
	}

	/** Sum of the areas of the feature bounds (with influence radius) of the features that write fine layers, rough and rounded up. */
	private static long featureArea(PlanDocument doc, ExtensionRegistry reg) {
		long area = 0;
		try {
			for (io.github.sirgodless.plannedworld.api.model.PlacedFeature f : GridIndex.build(doc, reg).all()) {
				io.github.sirgodless.plannedworld.api.model.FeatureType t = reg.type(f.feature().type()).orElse(null);
				if (t != null && t.shaper() == null && t.plot() == null && t.plots() == null) {
					continue; // nothing writes the fine layers for this feature (a continent, for example): its area costs nothing
				}
				io.github.sirgodless.plannedworld.api.model.Box b = f.bounds();
				area += (long) Math.ceil((b.maxX() - b.minX()) * (b.maxZ() - b.minZ()));
			}
		} catch (RuntimeException e) {
			return doc.worldSize() * doc.worldSize(); // invalid document: estimate without index, worst case
		}
		return area;
	}

	/**
	 * Bakes the document. If it is in random mode, the generators add their features first (see {@link Generation}); the
	 * document that is stored is the one with these features.
	 */
	public static BakeResult bake(PlanDocument input, ExtensionRegistry reg, Path target, BakeOptions opt) {
		PlanDocument doc = input;
		Path abs = target.toAbsolutePath().normalize();
		Path parent = abs.getParent();
		if (parent == null) {
			throw new BakeException(LocalizedText.of("bake.error.bad_target", abs.toString()));
		}
		checkResources(doc, reg, opt, abs, parent);

		Path temp = abs.resolveSibling(abs.getFileName() + SUFFIX_TEMP);
		Path old = abs.resolveSibling(abs.getFileName() + SUFFIX_OLD);
		boolean done = false;
		try {
			deleteTree(temp); // leftover of an earlier aborted bake
			deleteTree(old);
			check(opt);
			List<Message> messages = new ArrayList<>();
			if (doc.random()) {
				Generation.Result gen = Generation.run(doc, reg, opt);
				doc = gen.document();
				messages.addAll(gen.messages());
				checkResources(doc, reg, opt, abs, parent); // the generated features can enlarge the fine layers
			}
			opt.progress().report("bake.step.validate", 0.3);
			PlanResult result = PlanRunner.run(doc, reg, opt.threads());
			messages.addAll(result.messages());
			check(opt);
			Files.createDirectories(temp.resolve(FIELDS_DIR));
			opt.progress().report("bake.step.write", 0.4);
			byte[] docBytes = DocumentCodec.encode(doc);
			Files.write(temp.resolve(DOCUMENT), docBytes);
			Files.write(temp.resolve(RESOLVED), ResolvedFile.encode(result.resolved(), messages));

			List<String> names = new ArrayList<>();
			List<String> ids = new ArrayList<>();
			int n = 0;
			for (FieldDef def : reg.fields()) {
				check(opt);
				TiledField level0 = result.fields().get(def.id());
				String file = def.id().namespace() + "_" + def.id().name() + ".pwfd";
				List<TiledField> levels = Pyramid.build(level0, def, doc.worldSize());
				FieldFile.write(temp.resolve(FIELDS_DIR).resolve(file), def, doc.worldSize(), levels);
				names.add(file);
				ids.add(def.id().toString());
				n++;
				opt.progress().report("bake.step.write", 0.4 + 0.5 * n / reg.fields().size());
			}
			String fieldsChecksum = result.fieldsChecksum();
			Manifest m = new Manifest(result.documentChecksum(), fieldsChecksum, ids, names);
			Files.write(temp.resolve(MANIFEST), m.encode());
			check(opt);

			// swap: the old plan is deleted only after the new one was moved successfully
			boolean hadOld = Files.exists(abs);
			if (hadOld) {
				Files.move(abs, old, StandardCopyOption.ATOMIC_MOVE);
			}
			try {
				Files.move(temp, abs, StandardCopyOption.ATOMIC_MOVE);
			} catch (IOException | RuntimeException e) {
				if (hadOld) {
					Files.move(old, abs, StandardCopyOption.ATOMIC_MOVE);
				}
				throw e;
			}
			done = true;
			deleteTree(old);
			opt.progress().report("bake.step.done", 1);
			return new BakeResult(abs, List.copyOf(messages), result.documentChecksum(), fieldsChecksum);
		} catch (BakeException | PlanValidationException | MissingExtensionException e) {
			throw e;
		} catch (OutOfMemoryError e) {
			throw new BakeException(LocalizedText.of("bake.error.memory"), e);
		} catch (IOException | RuntimeException e) {
			throw new BakeException(LocalizedText.of("bake.error.io", abs.toString(), String.valueOf(e.getMessage())), e);
		} finally {
			if (!done) {
				deleteTree(temp);
			}
		}
	}

	/** Rejects the bake beforehand if the fields would not fit into the memory or onto the disk. */
	private static void checkResources(PlanDocument doc, ExtensionRegistry reg, BakeOptions opt, Path abs, Path parent) {
		BakeEstimate est = estimate(doc, reg);
		long allowed = (long) (opt.maxHeapBytes() * opt.maxHeapFraction());
		if (est.memoryBytes() > allowed) {
			throw new BakeRejectedException(LocalizedText.of("bake.rejected.memory", Long.toString(est.memoryBytes() >> 20),
					Long.toString(allowed >> 20)));
		}
		try {
			Files.createDirectories(parent);
			long free = Files.getFileStore(parent).getUsableSpace();
			if (est.diskBytes() + (64L << 20) > free) {
				throw new BakeRejectedException(LocalizedText.of("bake.rejected.disk", Long.toString(est.diskBytes() >> 20),
						Long.toString(free >> 20)));
			}
		} catch (IOException e) {
			throw new BakeException(LocalizedText.of("bake.error.io", abs.toString(), String.valueOf(e.getMessage())), e);
		}
	}

	private static void check(BakeOptions opt) {
		if (opt.cancel().getAsBoolean()) {
			throw new BakeException(LocalizedText.of("bake.error.cancelled"));
		}
	}

	/** Deletes a folder with its content if it exists. Errors while cleaning up are not fatal. */
	static void deleteTree(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try {
			Files.walkFileTree(dir, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
					Files.deleteIfExists(f);
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
					Files.deleteIfExists(d);
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (IOException ignored) {
			// stays behind as .baking and is removed at the next bake
		}
	}

	/** Table of contents of a baked plan. */
	record Manifest(String documentChecksum, String fieldsChecksum, List<String> fieldIds, List<String> fileNames) {

		private static final byte[] MAGIC = {'P', 'W', 'P', 'M'};

		byte[] encode() {
			Bin.Writer w = new Bin.Writer();
			for (byte b : MAGIC) {
				w.u8(b);
			}
			w.u8(0);
			w.u8(1);
			w.string(BAKER_VERSION);
			w.string(documentChecksum);
			w.string(fieldsChecksum);
			w.varint(fieldIds.size());
			for (int i = 0; i < fieldIds.size(); i++) {
				w.string(fieldIds.get(i));
				w.string(fileNames.get(i));
			}
			return Crc.append(w.toBytes());
		}

		static Manifest decode(byte[] data) {
			if (!Crc.verify(data)) {
				throw new DocumentFormatException("Table of contents is corrupted or truncated");
			}
			Bin.Reader r = new Bin.Reader(data, 0, data.length - 4);
			for (byte b : MAGIC) {
				if (r.u8() != (b & 0xFF)) {
					throw new DocumentFormatException("No table of contents");
				}
			}
			int version = (r.u8() << 8) | r.u8();
			if (version != 1) {
				throw new DocumentFormatException("Table of contents has version " + version);
			}
			r.string(); // baker version, for information only
			String doc = r.string();
			String fields = r.string();
			int n = r.count(2);
			List<String> ids = new ArrayList<>();
			List<String> files = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				ids.add(r.string());
				String f = r.string();
				if (f.contains("/") || f.contains("\\") || f.contains("..")) {
					throw new DocumentFormatException("Invalid file name in the table of contents");
				}
				files.add(f);
			}
			return new Manifest(doc, fields, ids, files);
		}
	}

	/** Cleans up leftover folders of an earlier aborted bake next to the target. */
	public static void cleanup(Path target) {
		Path abs = target.toAbsolutePath().normalize();
		Path parent = abs.getParent();
		if (parent == null) {
			return;
		}
		deleteTree(abs.resolveSibling(abs.getFileName() + SUFFIX_TEMP));
		Path old = abs.resolveSibling(abs.getFileName() + SUFFIX_OLD);
		if (Files.exists(old) && !Files.exists(abs)) {
			try {
				Files.move(old, abs, StandardCopyOption.ATOMIC_MOVE); // the bake aborted after moving the old plan away
			} catch (IOException ignored) {
				// stays behind
			}
		} else {
			deleteTree(old);
		}
	}
}
