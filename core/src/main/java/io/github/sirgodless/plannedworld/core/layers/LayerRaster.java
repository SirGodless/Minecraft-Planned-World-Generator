package io.github.sirgodless.plannedworld.core.layers;

import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.core.terrain.Probe;
import io.github.sirgodless.plannedworld.core.terrain.TerrainSampler;
import java.util.List;

/**
 * Tiles and samples of the layers. A tile has the same geometry as a {@link PlanRaster} tile (128 x 128 pixels, zoom level,
 * tile coordinates). Per pixel the value is quantized to 16 bits: continuous layers as 0 to 65534 over the color range of
 * the layer, categorical layers as the id; {@link #NONE} is "nothing here". The pixel is the raw value at the center of
 * its block square, without any smoothing: it is meant for looking at the data.
 */
public final class LayerRaster {

	public static final int NONE = 0xFFFF;
	private static final int MAX = 0xFFFE;

	private LayerRaster() {
	}

	public static int quantize(Layer layer, int seaLevel, double v) {
		if (Double.isNaN(v)) {
			return NONE;
		}
		if (layer.categorical()) {
			return Math.max(0, Math.min(MAX, (int) Math.round(v)));
		}
		return (int) Math.round(layer.fraction(v, seaLevel) * MAX);
	}

	/** Value of a quantized pixel; for continuous layers only as exact as the quantization. */
	public static double dequantize(Layer layer, int seaLevel, int q) {
		if (q == NONE) {
			return Double.NaN;
		}
		return layer.categorical() ? q : layer.valueAt(q / (double) MAX, seaLevel);
	}

	/** One tile of a layer. Pixels outside the world are {@link #NONE}. */
	public static short[] render(TerrainSampler sampler, long worldSize, Layer layer, Mode mode, int level, int tx, int tz) {
		if (level < 0 || level > PlanRaster.MAX_LEVEL) {
			throw new IllegalArgumentException("Zoom level " + level);
		}
		int step = PlanRaster.step(level);
		long x0 = (long) tx * PlanRaster.TILE * step;
		long z0 = (long) tz * PlanRaster.TILE * step;
		long half = worldSize / 2;
		int sea = sampler.seaLevel();
		short[] out = new short[PlanRaster.TILE * PlanRaster.TILE];
		for (int j = 0; j < PlanRaster.TILE; j++) {
			long z = z0 + (long) j * step + step / 2;
			for (int i = 0; i < PlanRaster.TILE; i++) {
				long x = x0 + (long) i * step + step / 2;
				int q = NONE;
				if (x >= -half && x < half && z >= -half && z < half) {
					Probe p = sampler.probe((int) x, (int) z);
					q = quantize(layer, sea, layer.value(p, mode));
				}
				out[j * PlanRaster.TILE + i] = (short) q;
			}
		}
		return out;
	}

	/**
	 * The surroundings of a position: values of one layer on a square grid around the center, and all layers at the center.
	 *
	 * @param plan plan values of the layer on the grid, row by row (north to south); {@code NaN} where there is nothing
	 * @param actual actual values on the grid
	 * @param centerPlan plan value of every layer ({@link Layers#ALL} order) at the center
	 * @param centerActual actual value of every layer at the center
	 */
	public record Around(int n, double spacing, float[] plan, float[] actual, double[] centerPlan, double[] centerActual) {
	}

	/**
	 * Samples {@code n x n} points with {@code spacing} blocks between them; the middle point lies exactly on
	 * (cx, cz) ({@code n} must be odd). Points outside the world are {@code NaN}.
	 */
	public static Around around(TerrainSampler sampler, long worldSize, Layer layer, int cx, int cz, int n, double spacing) {
		if (n < 1 || n % 2 == 0) {
			throw new IllegalArgumentException("n must be odd: " + n);
		}
		long half = worldSize / 2;
		float[] plan = new float[n * n];
		float[] actual = new float[n * n];
		int mid = n / 2;
		for (int j = 0; j < n; j++) {
			for (int i = 0; i < n; i++) {
				long x = Math.round(cx + (i - mid) * spacing);
				long z = Math.round(cz + (j - mid) * spacing);
				if (x < -half || x >= half || z < -half || z >= half) {
					plan[j * n + i] = Float.NaN;
					actual[j * n + i] = Float.NaN;
					continue;
				}
				Probe p = sampler.probe((int) x, (int) z);
				plan[j * n + i] = (float) layer.value(p, Mode.PLAN);
				actual[j * n + i] = (float) layer.value(p, Mode.ACTUAL);
			}
		}
		List<Layer> all = Layers.ALL;
		double[] cp = new double[all.size()];
		double[] ca = new double[all.size()];
		if (cx >= -half && cx < half && cz >= -half && cz < half) {
			Probe p = sampler.probe(cx, cz);
			for (int k = 0; k < all.size(); k++) {
				cp[k] = all.get(k).value(p, Mode.PLAN);
				ca[k] = all.get(k).value(p, Mode.ACTUAL);
			}
		} else {
			java.util.Arrays.fill(cp, Double.NaN);
			java.util.Arrays.fill(ca, Double.NaN);
		}
		return new Around(n, spacing, plan, actual, cp, ca);
	}
}
