package io.github.sirgodless.plannedworld.api.generate;

/** Deterministic random stream. */
public interface Rng {
	long nextLong();

	double nextDouble();

	/** Uniformly distributed in [0, bound). */
	int nextInt(int bound);
}
