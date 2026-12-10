package io.github.sirgodless.plannedworld.core.bake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.registry.MissingExtensionException;
import io.github.sirgodless.plannedworld.core.run.PlanResult;
import io.github.sirgodless.plannedworld.core.run.PlanRunner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlanStoreTest {

	private static ExtensionRegistry reg() {
		return ExtensionRegistry.of(List.of(new BaseExtension()));
	}

	private static BakeOptions opts() {
		return BakeOptions.defaults(2);
	}

	@Test
	void roundTripKeepsValuesAndChecksums(@TempDir Path tmp) throws Exception {
		PlanDocument doc = PlanDocument.empty(8192, 77);
		Path dir = tmp.resolve("plan");
		BakeResult res = PlanBaker.bake(doc, reg(), dir, opts());
		PlanResult mem = PlanRunner.run(doc, reg(), 1);
		assertEquals(mem.fieldsChecksum(), res.fieldsChecksum());
		assertEquals(DocumentCodec.checksum(doc), res.documentChecksum());
		try (BakedPlan plan = BakedPlan.open(dir, 64)) {
			assertEquals(doc, plan.document());
			assertEquals(res.fieldsChecksum(), plan.fieldsChecksum());
			assertTrue(plan.verifyDeep(reg()));
			for (Id f : List.of(StandardFields.HEIGHT, StandardFields.MOISTURE, StandardFields.TEMPERATURE)) {
				for (int i = 0; i < 300; i++) {
					double x = (i * 7919L % 8000) - 4000 + 0.37;
					double z = (i * 104729L % 8000) - 4000 + 0.61;
					assertEquals(mem.fields().get(f).sample(x, z), plan.sample(f, x, z), 0.0, f + " " + x + "," + z);
				}
			}
			assertTrue(Files.isDirectory(dir.resolve("fields")));
		}
		assertNoLeftovers(tmp);
	}

	@Test
	void pyramidLevelsAreAveragesAndLargeWorldsHaveSeveralLevels(@TempDir Path tmp) throws Exception {
		// 65536 blocks at 8 blocks per cell are 8192 cells per side: 6 levels down to 256
		assertEquals(6, Pyramid.levelsFor(8192));
		assertEquals(1, Pyramid.levelsFor(256));
		assertEquals(2, Pyramid.levelsFor(257));
		PlanDocument doc = PlanDocument.empty(16384, 5);
		Path dir = tmp.resolve("p");
		PlanBaker.bake(doc, reg(), dir, opts());
		try (BakedPlan plan = BakedPlan.open(dir, 64)) {
			Id h = StandardFields.HEIGHT;
			assertEquals(plan.levels(h), Pyramid.levelsFor(16384 / 8));
			// A coarse level is close to the mean of the fine cells below it
			double coarse = plan.sampleLevel(h, 3, 100, -200);
			double sum = 0;
			int n = 0;
			for (int dx = -48; dx <= 48; dx += 8) {
				for (int dz = -48; dz <= 48; dz += 8) {
					sum += plan.sample(h, 100 + dx, -200 + dz);
					n++;
				}
			}
			assertEquals(sum / n, coarse, 25.0);
			assertThrows(IllegalArgumentException.class, () -> plan.sampleLevel(h, 99, 0, 0));
		}
	}

	@Test
	void rebakeReplacesAndKeepsNoLeftovers(@TempDir Path tmp) {
		Path dir = tmp.resolve("plan");
		BakeResult a = PlanBaker.bake(PlanDocument.empty(4096, 1), reg(), dir, opts());
		BakeResult b = PlanBaker.bake(PlanDocument.empty(4096, 2), reg(), dir, opts());
		assertNotEquals(a.fieldsChecksum(), b.fieldsChecksum());
		try (BakedPlan plan = BakedPlan.open(dir, 16)) {
			assertEquals(2, plan.document().seed());
		}
		assertNoLeftovers(tmp);
	}

	@Test
	void cancelledBakeLeavesOldPlanAndNoTempFolder(@TempDir Path tmp) {
		Path dir = tmp.resolve("plan");
		BakeResult first = PlanBaker.bake(PlanDocument.empty(4096, 1), reg(), dir, opts());
		int[] calls = {0};
		BakeOptions cancel = opts().withCancel(() -> ++calls[0] >= 3);
		BakeException e = assertThrows(BakeException.class, () -> PlanBaker.bake(PlanDocument.empty(4096, 9), reg(), dir, cancel));
		assertEquals("bake.error.cancelled", e.text().key());
		try (BakedPlan plan = BakedPlan.open(dir, 16)) {
			assertEquals(first.fieldsChecksum(), plan.fieldsChecksum());
			assertEquals(1, plan.document().seed());
		}
		assertNoLeftovers(tmp);
	}

	@Test
	void failedBakeOfAnInvalidDocumentLeavesNothing(@TempDir Path tmp) {
		Path dir = tmp.resolve("plan");
		PlanDocument bad = PlanDocument.empty(4096, 1).withExtensions(List.of(new PlanDocument.ExtensionRef(Id.parse("nope:missing"), "1")));
		assertThrows(MissingExtensionException.class, () -> PlanBaker.bake(bad, reg(), dir, opts()));
		assertFalse(Files.exists(dir));
		assertNoLeftovers(tmp);
	}

	@Test
	void tooLargeWorldIsRejectedBeforeAnythingIsWritten(@TempDir Path tmp) {
		Path dir = tmp.resolve("plan");
		PlanDocument doc = PlanDocument.empty(1_000_000, 1);
		BakeRejectedException e = assertThrows(BakeRejectedException.class, () -> PlanBaker.bake(doc, reg(), dir, opts().withHeap(256L << 20)));
		assertEquals("bake.rejected.memory", e.text().key());
		assertFalse(Files.exists(dir));
		assertNoLeftovers(tmp);
		BakeEstimate est = PlanBaker.estimate(doc, reg());
		assertTrue(est.memoryBytes() > 1L << 30, "Estimate " + est.memoryBytes());
	}

	@Test
	void leftoverFromACrashedBakeIsCleanedUp(@TempDir Path tmp) throws IOException {
		Path dir = tmp.resolve("plan");
		Files.createDirectories(tmp.resolve("plan.baking/fields"));
		Files.writeString(tmp.resolve("plan.baking/junk"), "x");
		PlanBaker.bake(PlanDocument.empty(4096, 3), reg(), dir, opts());
		assertNoLeftovers(tmp);
		// The bake aborted after moving away: .old becomes the plan
		Files.move(dir, tmp.resolve("plan.old"));
		PlanBaker.cleanup(dir);
		assertTrue(Files.exists(dir.resolve("manifest.bin")));
		assertNoLeftovers(tmp);
	}

	@Test
	void damagedFilesAreDetected(@TempDir Path tmp) throws Exception {
		Path dir = tmp.resolve("plan");
		PlanBaker.bake(PlanDocument.empty(4096, 3), reg(), dir, opts());
		Path field = dir.resolve("fields").resolve("plannedworld_height.pwfd");
		byte[] ok = Files.readAllBytes(field);

		// truncated
		Files.write(field, java.util.Arrays.copyOf(ok, ok.length - 20));
		assertThrows(BakeException.class, () -> BakedPlan.open(dir, 8));
		Files.write(field, ok);

		// index corrupted
		byte[] bad = ok.clone();
		bad[bad.length - 30] ^= 0x55;
		Files.write(field, bad);
		assertThrows(BakeException.class, () -> BakedPlan.open(dir, 8));
		Files.write(field, ok);

		// tile corrupted: opening works, reading or the deep check fails
		bad = ok.clone();
		bad[bad.length / 3] ^= 0x7F;
		Files.write(field, bad);
		try (BakedPlan plan = BakedPlan.open(dir, 8)) {
			boolean detected;
			try {
				detected = !plan.verifyDeep(reg());
			} catch (RuntimeException e) {
				detected = true;
			}
			assertTrue(detected, "Corrupted tile was not detected");
		}
		Files.write(field, ok);

		// document changed
		Path doc = dir.resolve("document.pwpd");
		byte[] d = Files.readAllBytes(doc);
		Files.write(doc, PlanBaker.class.getName().getBytes());
		assertThrows(BakeException.class, () -> BakedPlan.open(dir, 8));
		Files.write(doc, d);

		// directory corrupted
		Path man = dir.resolve("manifest.bin");
		byte[] m = Files.readAllBytes(man);
		m[10] ^= 1;
		Files.write(man, m);
		assertThrows(BakeException.class, () -> BakedPlan.open(dir, 8));
		m[10] ^= 1;
		Files.write(man, m);
		try (BakedPlan plan = BakedPlan.open(dir, 8)) {
			assertTrue(plan.verifyDeep(reg()));
		}
	}

	@Test
	void documentFromAnotherSeedDoesNotMatchTheManifest(@TempDir Path tmp) throws Exception {
		Path dir = tmp.resolve("a");
		Path other = tmp.resolve("b");
		PlanBaker.bake(PlanDocument.empty(4096, 1), reg(), dir, opts());
		PlanBaker.bake(PlanDocument.empty(4096, 2), reg(), other, opts());
		Files.copy(other.resolve("document.pwpd"), dir.resolve("document.pwpd"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		BakeException e = assertThrows(BakeException.class, () -> BakedPlan.open(dir, 8));
		assertEquals("bake.error.checksum_document", e.text().key());
	}

	@Test
	void concurrentReadsGiveTheSameValues(@TempDir Path tmp) throws Exception {
		Path dir = tmp.resolve("plan");
		PlanBaker.bake(PlanDocument.empty(16384, 8), reg(), dir, opts());
		try (BakedPlan plan = BakedPlan.open(dir, 8)) { // small cache: lots of eviction
			double[] expect = new double[400];
			for (int i = 0; i < expect.length; i++) {
				expect[i] = plan.sample(StandardFields.HEIGHT, i * 40 - 8000, i * 17 - 3000);
			}
			Thread[] ts = new Thread[6];
			boolean[] ok = {true};
			for (int t = 0; t < ts.length; t++) {
				ts[t] = new Thread(() -> {
					for (int rep = 0; rep < 5; rep++) {
						for (int i = expect.length - 1; i >= 0; i--) {
							if (plan.sample(StandardFields.HEIGHT, i * 40 - 8000, i * 17 - 3000) != expect[i]) {
								ok[0] = false;
							}
						}
					}
				});
				ts[t].start();
			}
			for (Thread t : ts) {
				t.join();
			}
			assertTrue(ok[0]);
		}
	}

	private static void assertNoLeftovers(Path root) {
		try (Stream<Path> s = Files.list(root)) {
			s.forEach(p -> {
				String n = p.getFileName().toString();
				assertFalse(n.endsWith(".baking") || n.endsWith(".old"), "Left over: " + n);
			});
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
