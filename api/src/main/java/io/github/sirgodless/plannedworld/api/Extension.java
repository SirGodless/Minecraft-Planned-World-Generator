package io.github.sirgodless.plannedworld.api;

/** Eine Erweiterung. Auch die eigenen Features sind Erweiterungen (Entwurf, Grundsatz 6). */
public interface Extension {

	Id id();

	/** Version, Teil der Weltidentitaet. */
	String version();

	void register(Registry registry);
}
