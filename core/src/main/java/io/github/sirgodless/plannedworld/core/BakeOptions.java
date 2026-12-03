package io.github.sirgodless.plannedworld.core;

import java.util.function.BooleanSupplier;

/**
 * Einstellungen fuers Backen. {@code maxHeapFraction}: Anteil des maximalen Heaps, den die Felder im
 * Speicher belegen duerfen. {@code cancel} wird zwischen den Schritten abgefragt.
 */
public record BakeOptions(int threads, double maxHeapFraction, long maxHeapBytes, BooleanSupplier cancel, Progress progress) {

	/** Fortschritt: Schritt-Schluessel (fuer die Anzeige) und Anteil 0..1. */
	@FunctionalInterface
	public interface Progress {
		void report(String step, double fraction);
	}

	public static BakeOptions defaults(int threads) {
		return new BakeOptions(threads, 0.6, Runtime.getRuntime().maxMemory(), () -> false, (s, f) -> {
		});
	}

	public BakeOptions withHeap(long bytes) {
		return new BakeOptions(threads, maxHeapFraction, bytes, cancel, progress);
	}

	public BakeOptions withCancel(BooleanSupplier c) {
		return new BakeOptions(threads, maxHeapFraction, maxHeapBytes, c, progress);
	}

	public BakeOptions withProgress(Progress p) {
		return new BakeOptions(threads, maxHeapFraction, maxHeapBytes, cancel, p);
	}
}
