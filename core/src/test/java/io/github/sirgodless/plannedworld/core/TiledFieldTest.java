package io.github.sirgodless.plannedworld.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.Id;
import org.junit.jupiter.api.Test;

class TiledFieldTest {

	private static TiledField field(long worldSize, int cell, int threads) {
		return new TiledField(new FieldDef(Id.parse("test:f"), cell, -1), worldSize, threads);
	}

	@Test
	void tilesAreCreatedLazily() {
		TiledField f = field(16384, 8, 1);
		assertEquals(2048, f.cellsPerSide());
		assertEquals(0, f.tileCount());
		assertEquals(-1, f.get(100, 100));
		f.set(100, 100, 5);
		f.set(600, 100, 7);
		assertEquals(2, f.tileCount());
		assertEquals(5, f.get(100, 100));
		assertEquals(7, f.get(600, 100));
		assertEquals(-1, f.get(101, 100));
	}

	@Test
	void readsOutsideTheWorldGiveTheDefault() {
		TiledField f = field(1024, 8, 1);
		assertEquals(-1, f.get(-1, 0));
		assertEquals(-1, f.get(0, 128));
		assertThrows(IndexOutOfBoundsException.class, () -> f.set(128, 0, 1));
	}

	@Test
	void worldSizeNotMultipleOfCellStillCoversTheWorld() {
		TiledField f = field(1000, 8, 1);
		assertEquals(125, f.cellsPerSide());
		TiledField g = field(1001, 8, 1);
		assertEquals(126, g.cellsPerSide());
	}

	@Test
	void sampleInterpolatesBetweenCellCenters() {
		TiledField f = field(1024, 8, 1);
		f.fill((x, z) -> x);
		// Zellmitten liegen bei -508, -500, ...; x ist exakt linear, also auch das bilineare Ergebnis
		assertEquals(0.0, f.sample(0, 0), 1e-4);
		assertEquals(-123.0, f.sample(-123, 77), 1e-3);
		assertEquals(300.5, f.sample(300.5, -200), 1e-3);
	}

	@Test
	void fillUsesCellCenters() {
		TiledField f = field(1024, 8, 1);
		f.fill((x, z) -> x * 1000 + z);
		assertEquals(f.centerX(0) * 1000 + f.centerX(5), f.get(0, 5), 1e-2);
		assertEquals(-508.0, f.centerX(0));
	}

	@Test
	void fillGivesTheSameResultForAnyThreadCount() {
		String reference = null;
		for (int threads : new int[] {1, 2, 3, 4, 7, 16}) {
			TiledField f = field(8192, 8, threads);
			f.fill((x, z) -> Math.floor(x * 0.37) + Math.floor(z * 0.11) * 0.5);
			if (reference == null) {
				reference = f.checksum();
			}
			assertEquals(reference, f.checksum(), "Threads: " + threads);
		}
	}

	@Test
	void checksumDependsOnValues() {
		TiledField a = field(1024, 8, 1);
		TiledField b = field(1024, 8, 1);
		a.fill((x, z) -> 1);
		b.fill((x, z) -> 1);
		assertEquals(a.checksum(), b.checksum());
		b.set(3, 3, 2);
		org.junit.jupiter.api.Assertions.assertNotEquals(a.checksum(), b.checksum());
	}

	@Test
	void hugeWorldsNeedNoHugeArrays() {
		// 1 Mio. Bloecke mit 8 Bloecken je Zelle: 125000 Zellen je Seite, aber nur benutzte Kacheln liegen im Speicher
		TiledField f = field(1_000_000, 8, 1);
		assertEquals(125_000, f.cellsPerSide());
		f.set(124_999, 124_999, 3);
		assertEquals(3, f.get(124_999, 124_999));
		assertEquals(1, f.tileCount());
	}
}
