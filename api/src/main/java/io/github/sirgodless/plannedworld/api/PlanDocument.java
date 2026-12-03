package io.github.sirgodless.plannedworld.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Das Plan-Dokument (Entwurf, Abschnitt 3): Weltidentitaet. Koordinaten liegen im Bereich
 * [-worldSize/2, worldSize/2) in Bloecken.
 */
public record PlanDocument(
		long worldSize,
		long seed,
		List<ExtensionRef> extensions,
		SortedSet<String> blocked,
		List<Feature> features,
		List<RawField> unknown) {

	/** Erweiterung mit Version, Teil der Weltidentitaet. */
	public record ExtensionRef(Id id, String version) {
	}

	public PlanDocument {
		if (worldSize <= 0) {
			throw new IllegalArgumentException("Weltgroesse muss positiv sein");
		}
		List<ExtensionRef> ext = new ArrayList<>(extensions);
		ext.sort(Comparator.comparing(ExtensionRef::id));
		extensions = List.copyOf(ext);
		blocked = Collections.unmodifiableSortedSet(new TreeSet<>(blocked));
		List<Feature> f = new ArrayList<>(features);
		f.sort(Comparator.comparing(Feature::id));
		features = List.copyOf(f);
		unknown = List.copyOf(unknown);
	}

	public static PlanDocument empty(long worldSize, long seed) {
		return new PlanDocument(worldSize, seed, List.of(), new TreeSet<>(), List.of(), List.of());
	}

	public PlanDocument withFeatures(List<Feature> f) {
		return new PlanDocument(worldSize, seed, extensions, blocked, f, unknown);
	}

	public PlanDocument withExtensions(List<ExtensionRef> e) {
		return new PlanDocument(worldSize, seed, e, blocked, features, unknown);
	}

	public PlanDocument withBlocked(java.util.Collection<String> b) {
		return new PlanDocument(worldSize, seed, extensions, new TreeSet<>(b), features, unknown);
	}

	public PlanDocument withUnknown(List<RawField> u) {
		return new PlanDocument(worldSize, seed, extensions, blocked, features, u);
	}
}
