package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Rng;

/** SplitMix64. */
public final class SplitMixRng implements Rng {

	private long state;

	public SplitMixRng(long seed) {
		this.state = seed;
	}

	/** Strom eines Features: nur Seed und Feature-ID bestimmen ihn. */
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
			throw new IllegalArgumentException("bound muss positiv sein");
		}
		return (int) ((nextLong() >>> 1) % bound);
	}
}
