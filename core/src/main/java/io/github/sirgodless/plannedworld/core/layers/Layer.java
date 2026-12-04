package io.github.sirgodless.plannedworld.core.layers;

import io.github.sirgodless.plannedworld.core.terrain.Probe;
import java.util.List;

/**
 * One value that the debug views can show over the map and next to the player: a field of the plan or something the terrain
 * derives from the fields. For every position the layer gives two values, the {@link Mode#PLAN plan value} and the
 * {@link Mode#ACTUAL actual value}. {@code NaN} means "nothing here" (no water level, no feature).
 *
 * <p>Continuous layers have a fixed range for the colors (so a color means the same everywhere); categorical layers
 * (biome, rule, surface block) have whole-number values that name a category.
 */
public final class Layer {

	/** Reads a value from a probe. */
	@FunctionalInterface
	public interface Getter {
		double get(Probe p, Mode mode);
	}

	@FunctionalInterface
	public interface Range {
		double at(int seaLevel);
	}

	private final String id;
	private final Ramp ramp;
	private final Range min;
	private final Range max;
	private final boolean log;
	private final Getter getter;
	private final List<String> categories;
	private final int[] categoryColors;
	private final String unit;

	Layer(String id, Ramp ramp, Range min, Range max, boolean log, String unit, Getter getter) {
		this.id = id;
		this.ramp = ramp;
		this.min = min;
		this.max = max;
		this.log = log;
		this.unit = unit;
		this.getter = getter;
		this.categories = null;
		this.categoryColors = null;
	}

	Layer(String id, List<String> categories, int[] categoryColors, Getter getter) {
		if (categories.size() != categoryColors.length) {
			throw new IllegalArgumentException("One color per category: " + id);
		}
		this.id = id;
		this.ramp = null;
		this.min = null;
		this.max = null;
		this.log = false;
		this.unit = "";
		this.getter = getter;
		this.categories = List.copyOf(categories);
		this.categoryColors = categoryColors.clone();
	}

	/** Name; the lang key of the client is {@code plannedworld.layer.<id>}. */
	public String id() {
		return id;
	}

	public boolean categorical() {
		return categories != null;
	}

	public String unit() {
		return unit;
	}

	public double value(Probe p, Mode mode) {
		return getter.get(p, mode);
	}

	/** Lower end of the color scale (continuous layers). */
	public double min(int seaLevel) {
		return min.at(seaLevel);
	}

	/** Upper end of the color scale (continuous layers). */
	public double max(int seaLevel) {
		return max.at(seaLevel);
	}

	/** Position of the value on the color scale, 0 to 1; {@code NaN} stays {@code NaN}. For categories: the id. */
	public double fraction(double v, int seaLevel) {
		if (Double.isNaN(v) || categorical()) {
			return v;
		}
		double lo = min(seaLevel);
		double hi = max(seaLevel);
		if (log) {
			v = Math.log10(1 + Math.max(0, v));
			lo = Math.log10(1 + Math.max(0, lo));
			hi = Math.log10(1 + Math.max(0, hi));
		}
		return Math.max(0, Math.min(1, (v - lo) / (hi - lo)));
	}

	/** Inverse of {@link #fraction} for continuous layers. */
	public double valueAt(double fraction, int seaLevel) {
		double lo = min(seaLevel);
		double hi = max(seaLevel);
		if (log) {
			double l = Math.log10(1 + Math.max(0, lo));
			double h = Math.log10(1 + Math.max(0, hi));
			return Math.pow(10, l + fraction * (h - l)) - 1;
		}
		return lo + fraction * (hi - lo);
	}

	/** Color 0xRRGGBB of a value ({@code NaN} gives {@code -1}: draw nothing). */
	public int rgb(double v, int seaLevel) {
		if (Double.isNaN(v)) {
			return -1;
		}
		if (categorical()) {
			int i = (int) Math.round(v);
			return i >= 0 && i < categoryColors.length ? categoryColors[i] : 0x808080;
		}
		return ramp.rgb(fraction(v, seaLevel));
	}

	/** Color of a position on the color scale (continuous layers), 0xRRGGBB. */
	public int rgbOfFraction(double fraction) {
		return ramp.rgb(fraction);
	}

	/** All categories in id order (categorical layers). */
	public List<String> categories() {
		return categories;
	}

	public String categoryName(int id) {
		return categories != null && id >= 0 && id < categories.size() ? categories.get(id) : "?";
	}
}
