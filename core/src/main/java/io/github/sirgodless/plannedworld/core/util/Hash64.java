package io.github.sirgodless.plannedworld.core.util;

import io.github.sirgodless.plannedworld.api.math.Mix;
import java.nio.charset.StandardCharsets;

/**
 * A custom, fixed 64-bit mixing function. Not {@code String.hashCode} and not {@code java.util.Random},
 * so that the result depends only on this file.
 */
public final class Hash64 {

	private Hash64() {
	}

	/** SplitMix64 finalizer. */
	public static long mix(long z) {
		return Mix.mix(z);
	}

	/** FNV-1a over the UTF-8 bytes, mixed afterwards. */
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
