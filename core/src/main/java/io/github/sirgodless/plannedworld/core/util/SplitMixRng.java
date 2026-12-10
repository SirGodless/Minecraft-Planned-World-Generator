package io.github.sirgodless.plannedworld.core.util;

import io.github.sirgodless.plannedworld.api.generate.Rng;

/** SplitMix64. */
public final class SplitMixRng implements Rng {

	private long state;

	public SplitMixRng(long seed) {
		this.state = seed;
	}

	/** Stream of a feature: only seed and feature ID determine it. */
	public static SplitMixRng forFeature(long worldSeed, String featureId) {
		return new SplitMixRng(Hash64.combine(Hash64.mix(worldSeed), Hash64.of("feature:" + featureId)));
	}

	public static SplitMixRng forStage(long worldSeed, String stageId) {
		return new SplitMixRng(Hash64.combine(Hash64.mix(worldSeed), Hash64.of("stage:" + stageId)));
	}

	@Override
	public long nextLong() {
		state += 0x9E3779B97F4A7C15L;
		return Hash64.mix(state);
	}

	@Override
	public double nextDouble() {
		return (nextLong() >>> 11) * 0x1.0p-53;
	}

	@Override
	public int nextInt(int bound) {
		if (bound <= 0) {
			throw new IllegalArgumentException("bound must be positive");
		}
		return (int) ((nextLong() >>> 1) % bound);
	}
}
