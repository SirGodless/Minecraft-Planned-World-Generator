package io.github.sirgodless.plannedworld.api.model;

import io.github.sirgodless.plannedworld.api.Id;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The plan document (design doc, section 3): world identity. Coordinates are in the range
 * [-worldSize/2, worldSize/2) in blocks.
 */
public record PlanDocument(
		long worldSize,
		long seed,
		Dimensions dimensions,
		List<ExtensionRef> extensions,
		SortedSet<String> blocked,
		boolean random,
		List<Feature> features,
		List<RawField> unknown) {

	/** Extension with version, part of the world identity. */
	public record ExtensionRef(Id id, String version) {
	}

	/** Height range of the overworld and sea level in blocks. Part of the world identity. */
	public record Dimensions(int minY, int height, int seaLevel) {
		public static final Dimensions DEFAULT = new Dimensions(-64, 384, 63);

		public Dimensions {
			if (height <= 0 || height % 16 != 0 || minY % 16 != 0) {
				throw new IllegalArgumentException("minY and height must be multiples of 16, height positive");
			}
			if (seaLevel <= minY || seaLevel >= minY + height) {
				throw new IllegalArgumentException("Sea level is outside the height range");
			}
		}
	}

	public PlanDocument {
		if (worldSize <= 0) {
			throw new IllegalArgumentException("World size must be positive");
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
		return new PlanDocument(worldSize, seed, Dimensions.DEFAULT, List.of(), new TreeSet<>(), false, List.of(), List.of());
	}

	public PlanDocument withDimensions(Dimensions d) {
		return new PlanDocument(worldSize, seed, d, extensions, blocked, random, features, unknown);
	}

	public PlanDocument withFeatures(List<Feature> f) {
		return new PlanDocument(worldSize, seed, dimensions, extensions, blocked, random, f, unknown);
	}

	public PlanDocument withExtensions(List<ExtensionRef> e) {
		return new PlanDocument(worldSize, seed, dimensions, e, blocked, random, features, unknown);
	}

	public PlanDocument withBlocked(java.util.Collection<String> b) {
		return new PlanDocument(worldSize, seed, dimensions, extensions, new TreeSet<>(b), random, features, unknown);
	}

	/** Random mode on or off: whether the generators of the extensions add features from the seed when the plan is baked. */
	public PlanDocument withRandom(boolean r) {
		return new PlanDocument(worldSize, seed, dimensions, extensions, blocked, r, features, unknown);
	}

	public PlanDocument withUnknown(List<RawField> u) {
		return new PlanDocument(worldSize, seed, dimensions, extensions, blocked, random, features, u);
	}
}
