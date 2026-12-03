package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.PlanDocument;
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
 * Backt ein Plan-Dokument zu Feldern auf der Platte (Entwurf, Abschnitt 12). Sicher gegen Abbruch: alles
 * entsteht in einem Nachbarordner {@code <name>.baking} und ersetzt den Zielordner erst am Ende in einem
 * Schritt. Bei Fehler, Abbruch oder Speichermangel wird der Nachbarordner geloescht, ein vorhandener
 * gebackener Plan bleibt unveraendert.
 *
 * <p>Die Felder entstehen im Speicher (Kacheln, bei Bedarf); zu grosse Welten werden vorher mit einer
 * Meldung abgelehnt. Ein streamendes Backen fuer sehr grosse Welten kommt mit dem Editor-Meilenstein.
 */
public final class PlanBaker {

	static final String MANIFEST = "manifest.bin";
	static final String DOCUMENT = "document.pwpd";
	static final String FIELDS_DIR = "fields";
	static final String SUFFIX_TEMP = ".baking";
	static final String SUFFIX_OLD = ".old";
	static final String BAKER_VERSION = "1";

	private PlanBaker() {
	}

	/**
	 * Schaetzt den Bedarf aus Weltgroesse, Feldern und Flaeche der Feature-Bereiche, ohne etwas zu rechnen.
	 * Duenne Felder zaehlen nur die Flaeche der Bereiche, auf Kachelgroesse aufgerundet.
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
				overhead += (long) FieldDef.DENSE_TILE * FieldDef.DENSE_TILE * 8; // Kacheln am Rand
				worldCells += side * side;
			}
		}
		if (sparseFields > 0) {
			long area = featureArea(doc, reg);
			// je Seite eine Kachel Rand, und nie mehr als die ganze Welt
			long cellsPerFine = Math.min(doc.worldSize() * doc.worldSize(), area);
			long tile = FieldDef.SPARSE_TILE;
			long rounded = cellsPerFine + (long) (4 * Math.sqrt((double) cellsPerFine) * tile) + 4 * tile * tile;
			rounded = Math.min(rounded, doc.worldSize() * doc.worldSize() + 4 * tile * tile);
			cells += rounded * sparseFields;
			withPyramid += rounded * sparseFields * 4;
		}
		return new BakeEstimate(doc.worldSize(), reg.fields().size(), cells, withPyramid + overhead, withPyramid);
	}

	/** Summe der Flaechen der Feature-Grenzen (mit Einflussradius), grob und nach oben gerundet. */
	private static long featureArea(PlanDocument doc, ExtensionRegistry reg) {
		long area = 0;
		try {
			for (io.github.sirgodless.plannedworld.api.PlacedFeature f : GridIndex.build(doc, reg).all()) {
				io.github.sirgodless.plannedworld.api.Box b = f.bounds();
				area += (long) Math.ceil((b.maxX() - b.minX()) * (b.maxZ() - b.minZ()));
			}
		} catch (RuntimeException e) {
			return doc.worldSize() * doc.worldSize(); // ungueltiges Dokument: Schaetzung ohne Index, schlimmster Fall
		}
		return area;
	}

	public static BakeResult bake(PlanDocument doc, ExtensionRegistry reg, Path target, BakeOptions opt) {
		Path abs = target.toAbsolutePath().normalize();
		Path parent = abs.getParent();
		if (parent == null) {
			throw new BakeException(LocalizedText.of("bake.error.bad_target", abs.toString()));
		}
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

		Path temp = abs.resolveSibling(abs.getFileName() + SUFFIX_TEMP);
		Path old = abs.resolveSibling(abs.getFileName() + SUFFIX_OLD);
		boolean done = false;
		try {
			deleteTree(temp); // Rest eines frueher abgebrochenen Backens
			deleteTree(old);
			check(opt);
			opt.progress().report("bake.step.validate", 0);
			PlanResult result = PlanRunner.run(doc, reg, opt.threads());
			check(opt);
			Files.createDirectories(temp.resolve(FIELDS_DIR));
			opt.progress().report("bake.step.write", 0.4);
			byte[] docBytes = DocumentCodec.encode(doc);
			Files.write(temp.resolve(DOCUMENT), docBytes);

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

			// Austausch: alter Plan wird erst nach dem erfolgreichen Verschieben des neuen geloescht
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
			return new BakeResult(abs, List.copyOf(result.messages()), result.documentChecksum(), fieldsChecksum);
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

	private static void check(BakeOptions opt) {
		if (opt.cancel().getAsBoolean()) {
			throw new BakeException(LocalizedText.of("bake.error.cancelled"));
		}
	}

	/** Loescht einen Ordner samt Inhalt, wenn er existiert. Fehler beim Aufraeumen sind nicht fatal. */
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
			// bleibt als .baking liegen und wird beim naechsten Backen entfernt
		}
	}

	/** Inhaltsverzeichnis eines gebackenen Plans. */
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
				throw new DocumentFormatException("Inhaltsverzeichnis ist beschaedigt oder abgeschnitten");
			}
			Bin.Reader r = new Bin.Reader(data, 0, data.length - 4);
			for (byte b : MAGIC) {
				if (r.u8() != (b & 0xFF)) {
					throw new DocumentFormatException("Kein Inhaltsverzeichnis");
				}
			}
			int version = (r.u8() << 8) | r.u8();
			if (version != 1) {
				throw new DocumentFormatException("Inhaltsverzeichnis hat Version " + version);
			}
			r.string(); // Baker-Version, nur zur Information
			String doc = r.string();
			String fields = r.string();
			int n = r.count(2);
			List<String> ids = new ArrayList<>();
			List<String> files = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				ids.add(r.string());
				String f = r.string();
				if (f.contains("/") || f.contains("\\") || f.contains("..")) {
					throw new DocumentFormatException("Ungueltiger Dateiname im Inhaltsverzeichnis");
				}
				files.add(f);
			}
			return new Manifest(doc, fields, ids, files);
		}
	}

	/** Bereinigt liegengebliebene Ordner eines frueher abgebrochenen Backens neben dem Ziel. */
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
				Files.move(old, abs, StandardCopyOption.ATOMIC_MOVE); // Backen brach nach dem Wegschieben ab
			} catch (IOException ignored) {
				// bleibt liegen
			}
		} else {
			deleteTree(old);
		}
	}
}
