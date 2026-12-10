package io.github.sirgodless.plannedworld.core.bake;

import java.util.function.BooleanSupplier;

/**
 * Settings for baking. {@code maxHeapFraction}: share of the maximum heap that the fields may occupy
 * in memory. {@code cancel} is polled between the steps.
 */
public record BakeOptions(int threads, double maxHeapFraction, long maxHeapBytes, BooleanSupplier cancel, Progress progress) {

	/** Progress: step key (for display) and fraction 0..1. */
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
