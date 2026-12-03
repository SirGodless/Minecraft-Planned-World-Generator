package io.github.sirgodless.plannedworld.api;

/** Deterministischer Zufallsstrom. */
public interface Rng {
	long nextLong();

	double nextDouble();

	/** Gleichverteilt in [0, bound). */
	int nextInt(int bound);
}
