package io.github.sirgodless.plannedworld.api;

/** An extension. The built-in features are extensions too (design doc, principle 6). */
public interface Extension {

	Id id();

	/** Version, part of the world identity. */
	String version();

	void register(Registry registry);
}
