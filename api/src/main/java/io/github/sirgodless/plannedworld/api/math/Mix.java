package io.github.sirgodless.plannedworld.api.math;

/**
 * The fixed 64-bit mixing function of the whole project (SplitMix64 finalizer). Seeds, feature streams and the value noise are
 * built on it, so that results depend only on this file and are the same on every platform.
 */
public final class Mix {

	private Mix() {
	}

	public static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}
}
