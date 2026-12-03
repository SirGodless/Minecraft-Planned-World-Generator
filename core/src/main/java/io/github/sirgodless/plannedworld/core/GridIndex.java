package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Box;
import io.github.sirgodless.plannedworld.api.Feature;
import io.github.sirgodless.plannedworld.api.FeatureIndex;
import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.Geometry;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.PlacedFeature;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Raumindex mit festem Gitter. Kinder liegen relativ zum Anker des Elternteils und werden hier absolut
 * aufgeloest. Ergebnisse sind nach Feature-ID sortiert und haengen nicht von der Einfuegereihenfolge ab.
 */
public final class GridIndex implements FeatureIndex {

	static final double CELL = 1024;
	/** Hoechstzahl Gitterzellen, ab der ein Feature in die Liste der grossen Eintraege kommt. */
	static final int MAX_CELLS = 4096;

	private final TreeMap<String, PlacedFeature> byId = new TreeMap<>();
	private final Map<Long, TreeSet<String>> cells = new HashMap<>();
	private final TreeSet<String> large = new TreeSet<>();

	private GridIndex() {
	}

	public static GridIndex build(PlanDocument doc, ExtensionRegistry reg) {
		GridIndex idx = new GridIndex();
		for (Feature f : doc.features()) {
			idx.place(f, null, 0, 0, reg);
		}
		for (PlacedFeature p : idx.byId.values()) {
			idx.insert(p);
		}
		return idx;
	}

	/** Gibt die Grenzen des Teilbaums zurueck. */
	private Box place(Feature f, String parentId, double dx, double dz, ExtensionRegistry reg) {
		Geometry abs = f.geometry().translated(dx, dz);
		double radius = reg.type(f.type()).map(FeatureType::influenceRadius).orElse(0.0);
		Box bounds = abs.bounds().expand(radius);
		for (Feature c : f.children()) {
			bounds = bounds.union(place(c, f.id(), abs.anchorX(), abs.anchorZ(), reg));
		}
		if (byId.containsKey(f.id())) {
			throw new IllegalArgumentException("Doppelte Feature-ID: " + f.id());
		}
		byId.put(f.id(), new PlacedFeature(f, abs, bounds, parentId));
		return bounds;
	}

	private void insert(PlacedFeature p) {
		long x0 = cell(p.bounds().minX());
		long x1 = cell(p.bounds().maxX());
		long z0 = cell(p.bounds().minZ());
		long z1 = cell(p.bounds().maxZ());
		long count = (x1 - x0 + 1) * (z1 - z0 + 1);
		if (count > MAX_CELLS) {
			large.add(p.feature().id());
			return;
		}
		for (long x = x0; x <= x1; x++) {
			for (long z = z0; z <= z1; z++) {
				cells.computeIfAbsent(key(x, z), k -> new TreeSet<>()).add(p.feature().id());
			}
		}
	}

	private static long cell(double v) {
		return (long) Math.floor(v / CELL);
	}

	private static long key(long x, long z) {
		return (x << 32) ^ (z & 0xFFFFFFFFL);
	}

	@Override
	public List<PlacedFeature> query(Box box) {
		TreeSet<String> candidates = new TreeSet<>(large);
		long x0 = cell(box.minX());
		long x1 = cell(box.maxX());
		long z0 = cell(box.minZ());
		long z1 = cell(box.maxZ());
		if ((x1 - x0 + 1) * (z1 - z0 + 1) > MAX_CELLS) {
			candidates.addAll(byId.keySet());
		} else {
			for (long x = x0; x <= x1; x++) {
				for (long z = z0; z <= z1; z++) {
					TreeSet<String> c = cells.get(key(x, z));
					if (c != null) {
						candidates.addAll(c);
					}
				}
			}
		}
		List<PlacedFeature> result = new ArrayList<>();
		for (String id : candidates) {
			PlacedFeature p = byId.get(id);
			if (p.bounds().intersects(box)) {
				result.add(p);
			}
		}
		return result;
	}

	@Override
	public Optional<PlacedFeature> byId(String id) {
		return Optional.ofNullable(byId.get(id));
	}

	@Override
	public List<PlacedFeature> byType(Id type) {
		List<PlacedFeature> result = new ArrayList<>();
		for (PlacedFeature p : byId.values()) {
			if (p.feature().type().equals(type)) {
				result.add(p);
			}
		}
		return result;
	}

	@Override
	public List<PlacedFeature> all() {
		return List.copyOf(byId.values());
	}
}
