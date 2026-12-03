package io.github.sirgodless.plannedworld.core;

import java.nio.charset.StandardCharsets;

/**
 * Eigene, festgelegte 64-Bit-Mischung. Nicht {@code String.hashCode} und nicht {@code java.util.Random},
 * damit das Ergebnis nur von dieser Datei abhaengt.
 */
public final class Hash64 {

	private Hash64() {
	}

	/** SplitMix64-Endmischung. */
	public static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** FNV-1a ueber die UTF-8-Bytes, danach gemischt. */
	public static long of(String text) {
		long h = 0xcbf29ce484222325L;
		for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
			h ^= (b & 0xffL);
			h *= 0x100000001b3L;
		}
		return mix(h);
	}

	public static long combine(long a, long b) {
		return mix(a * 0x9E3779B97F4A7C15L + b);
	}
}
