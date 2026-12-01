package io.github.sirgodless.plannedworld.planner;

import java.util.ArrayList;
import java.util.List;

/**
 * Datengetriebene Biomregeln. Biome sind Zeichenketten (Vanilla-IDs in Version 1), nichts ist fest verdrahtet,
 * Erweiterungen koennen Regeln hinzufuegen. Eine Regel passt, wenn Temperatur, Feuchte und Hoehe ueber dem Meeresspiegel in ihren Bereichen liegen.
 * Die Regel mit der hoechsten Prioritaet gewinnt, bei Gleichstand die zuerst eingetragene.
 */
public final class BiomeTable {

	/** Eine Regel. Bereiche sind einschliesslich der Untergrenze und ausschliesslich der Obergrenze. */
	public record Rule(String biomeId, double tMin, double tMax, double mMin, double mMax, double eMin, double eMax, int priority) {
		boolean matches(double t, double m, double elevation) {
			return t >= tMin && t < tMax && m >= mMin && m < mMax && elevation >= eMin && elevation < eMax;
		}
	}

	private final List<Rule> rules;
	private final List<String> ids;

	public BiomeTable(List<Rule> rules) {
		List<Rule> sorted = new ArrayList<>(rules);
		// stabile Sortierung: hoehere Prioritaet zuerst
		sorted.sort((a, b) -> Integer.compare(b.priority, a.priority));
		this.rules = List.copyOf(sorted);
		List<String> all = new ArrayList<>();
		for (Rule r : rules) {
			if (!all.contains(r.biomeId)) {
				all.add(r.biomeId);
			}
		}
		this.ids = List.copyOf(all);
	}

	/** Alle Biom-IDs, in der Reihenfolge ihres ersten Auftretens. Der Index ist der Wert im Biom-Raster. */
	public List<String> ids() {
		return ids;
	}

	public int indexOf(String id) {
		return ids.indexOf(id);
	}

	/** Biom einer Landzelle. */
	public int classify(double temperature, double moisture, double elevationAboveSea) {
		for (Rule r : rules) {
			if (r.matches(temperature, moisture, elevationAboveSea)) {
				return ids.indexOf(r.biomeId);
			}
		}
		return ids.indexOf("minecraft:plains");
	}

	private static final double INF = 1e9;

	/** Startregeln: grobe Whittaker-Einteilung mit Vanilla-Biomen. */
	public static BiomeTable defaults() {
		List<Rule> r = new ArrayList<>();
		// Land, Grundregeln (niedrige Prioritaet)
		r.add(new Rule("minecraft:plains", 0.0, 1.01, 0.0, 1.5, -INF, INF, 0));
		// kalt
		r.add(new Rule("minecraft:snowy_plains", 0.0, 0.25, 0.0, 0.55, -INF, INF, 10));
		r.add(new Rule("minecraft:snowy_taiga", 0.0, 0.25, 0.55, 1.5, -INF, INF, 10));
		// kuehl
		r.add(new Rule("minecraft:plains", 0.25, 0.5, 0.0, 0.32, -INF, INF, 10));
		r.add(new Rule("minecraft:forest", 0.25, 0.5, 0.32, 0.55, -INF, INF, 10));
		r.add(new Rule("minecraft:taiga", 0.25, 0.5, 0.55, 1.5, -INF, INF, 10));
		// warm
		r.add(new Rule("minecraft:savanna", 0.5, 0.75, 0.0, 0.25, -INF, INF, 10));
		r.add(new Rule("minecraft:plains", 0.5, 0.75, 0.25, 0.42, -INF, INF, 10));
		r.add(new Rule("minecraft:forest", 0.5, 0.75, 0.42, 0.7, -INF, INF, 10));
		r.add(new Rule("minecraft:dark_forest", 0.5, 0.75, 0.7, 1.5, 12, INF, 10));
		r.add(new Rule("minecraft:swamp", 0.5, 0.75, 0.78, 1.5, -INF, 12, 20));
		// heiss
		r.add(new Rule("minecraft:desert", 0.75, 1.01, 0.0, 0.3, -INF, INF, 10));
		r.add(new Rule("minecraft:savanna", 0.75, 1.01, 0.3, 0.55, -INF, INF, 10));
		r.add(new Rule("minecraft:jungle", 0.75, 1.01, 0.55, 1.5, -INF, INF, 10));
		r.add(new Rule("minecraft:badlands", 0.75, 1.01, 0.0, 0.3, 28, INF, 30));
		// Gebirge nach Hoehe
		r.add(new Rule("minecraft:windswept_hills", 0.35, 1.01, 0.0, 1.5, 70, INF, 40));
		r.add(new Rule("minecraft:snowy_slopes", 0.0, 0.35, 0.0, 1.5, 80, INF, 40));
		r.add(new Rule("minecraft:stony_peaks", 0.35, 1.01, 0.0, 1.5, 115, INF, 50));
		r.add(new Rule("minecraft:frozen_peaks", 0.0, 0.35, 0.0, 1.5, 115, INF, 50));
		// Meer (Hoehe unter dem Meeresspiegel)
		r.add(new Rule("minecraft:ocean", 0.2, 0.8, 0.0, 1.5, -INF, -1.0, 70));
		r.add(new Rule("minecraft:deep_ocean", 0.2, 0.8, 0.0, 1.5, -INF, -24.0, 71));
		r.add(new Rule("minecraft:frozen_ocean", 0.0, 0.2, 0.0, 1.5, -INF, -1.0, 70));
		r.add(new Rule("minecraft:warm_ocean", 0.8, 1.01, 0.0, 1.5, -INF, -1.0, 70));
		// Strand (Hoehe ueber dem Meeresspiegel, kleine Werte)
		r.add(new Rule("minecraft:beach", 0.3, 1.01, 0.0, 1.5, -1.0, 1.5, 60));
		r.add(new Rule("minecraft:snowy_beach", 0.0, 0.3, 0.0, 1.5, -1.0, 1.5, 60));
		return new BiomeTable(r);
	}
}
