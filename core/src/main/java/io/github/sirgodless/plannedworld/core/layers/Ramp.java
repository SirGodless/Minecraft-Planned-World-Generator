package io.github.sirgodless.plannedworld.core.layers;

/** Color scales for the layers. {@code rgb(t)} maps {@code t} in 0 to 1 to a color 0xRRGGBB. */
public enum Ramp {
	/** Cold to hot: blue, cyan, green, yellow, red. For the temperature. */
	HEAT(new double[] {0, 0.25, 0.5, 0.75, 1}, new int[] {0x2c2cc8, 0x2cc8c8, 0x4cc84c, 0xe8e82c, 0xd62020}),
	/** Dry to wet: brown, olive, green, blue. For the moisture. */
	MOISTURE(new double[] {0, 0.35, 0.65, 1}, new int[] {0xb8862f, 0xc8c060, 0x4caf50, 0x1f5fbf}),
	/** Deep water, shallow water, lowland, hills, rock, snow. The sea level lies at about a third of the scale. */
	TERRAIN(new double[] {0, 0.29, 0.31, 0.33, 0.5, 0.7, 0.85, 1}, new int[] {0x0b1d51, 0x2d63b8, 0x8fc7e8, 0x7cb87a, 0xc8c070, 0x8b6a45, 0x9a9a9a, 0xffffff}),
	/** Dark violet to yellow, for plain quantities. */
	VIRIDIS(new double[] {0, 0.25, 0.5, 0.75, 1}, new int[] {0x440154, 0x3b528b, 0x21918c, 0x5ec962, 0xfde725}),
	/** Blue, white, red: values around zero. */
	SIGNED(new double[] {0, 0.5, 1}, new int[] {0x2166ac, 0xf7f7f7, 0xb2182b});

	private final double[] stops;
	private final int[] colors;

	Ramp(double[] stops, int[] colors) {
		this.stops = stops;
		this.colors = colors;
	}

	public int rgb(double t) {
		if (!(t > 0)) {
			return colors[0];
		}
		if (t >= 1) {
			return colors[colors.length - 1];
		}
		int i = 1;
		while (i < stops.length - 1 && t > stops[i]) {
			i++;
		}
		double f = (t - stops[i - 1]) / (stops[i] - stops[i - 1]);
		int a = colors[i - 1];
		int b = colors[i];
		int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
		int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
		int bl = (int) Math.round((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
		return (r << 16) | (g << 8) | bl;
	}
}
