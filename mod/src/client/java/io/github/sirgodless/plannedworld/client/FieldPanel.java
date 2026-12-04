package io.github.sirgodless.plannedworld.client;

import io.github.sirgodless.plannedworld.core.layers.Layer;
import io.github.sirgodless.plannedworld.core.layers.Layers;
import io.github.sirgodless.plannedworld.core.layers.Mode;
import io.github.sirgodless.plannedworld.map.MapPayloads.AroundData;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The side panel of the debug views: for the selected layer the values around the player, once as the plan stores them and
 * once as the terrain really uses them. For a continuous layer a legend of ten values from the smallest to the largest value
 * in the area, each with its color; for a layer of categories the categories in the area with their share. Below, every layer
 * at the position of the player. Drawn as part of the HUD and on the map screen.
 */
final class FieldPanel {

	private static final int WIDTH = 236;
	private static final int ROW = 10;
	private static final int BACK = 0xC8101018;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int DIM = 0xFFB0B0B8;
	private static final int ACCENT = 0xFFFFD866;
	private static final int TICKS = 10;

	private FieldPanel() {
	}

	/** HUD element: only while the panel is switched on and no screen is open. */
	static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!LayerClient.panelVisible() || mc.player == null || mc.gui.screen() != null) {
			return;
		}
		draw(g, mc.font, g.guiWidth() - WIDTH - 4, 4, g.guiHeight() - 8);
	}

	/** Formats a value; {@code NaN} is a dash. */
	static String format(double v) {
		if (Double.isNaN(v)) {
			return "-";
		}
		double a = Math.abs(v);
		if (a >= 1_000_000) {
			return String.format(Locale.ROOT, "%.2e", v);
		}
		if (a >= 1000) {
			return String.format(Locale.ROOT, "%.0f", v);
		}
		if (a >= 100) {
			return String.format(Locale.ROOT, "%.1f", v);
		}
		return String.format(Locale.ROOT, "%.3f", v);
	}

	private static String shortName(String category) {
		return category.startsWith("minecraft:") ? category.substring(10) : category;
	}

	/** Draws the panel with its upper left corner at (x, y); it is scaled down if it would be taller than {@code maxHeight}. */
	static void draw(GuiGraphicsExtractor g, Font font, int x, int y, int maxHeight) {
		Layer layer = LayerClient.layer();
		AroundData a = LayerClient.around();
		int sea = MapClient.seaLevel();
		String title = Component.translatable("plannedworld.layer." + layer.id()).getString()
				+ (layer.unit().isEmpty() ? "" : " (" + layer.unit() + ")");
		String subtitle = Component.translatable("plannedworld.panel.around", LayerClient.AROUND_RADIUS).getString();
		List<String> planCol = new ArrayList<>();
		List<Integer> planColors = new ArrayList<>();
		List<String> actualCol = new ArrayList<>();
		List<Integer> actualColors = new ArrayList<>();
		String hereP = "-";
		String hereA = "-";
		int hereColorP = -1;
		int hereColorA = -1;
		if (a != null) {
			int mid = (a.n() / 2) * a.n() + a.n() / 2;
			column(layer, a.plan(), sea, planCol, planColors);
			column(layer, a.actual(), sea, actualCol, actualColors);
			hereP = layer.categorical() ? categoryOf(layer, a.plan()[mid]) : format(a.plan()[mid]);
			hereA = layer.categorical() ? categoryOf(layer, a.actual()[mid]) : format(a.actual()[mid]);
			hereColorP = layer.rgb(a.plan()[mid], sea);
			hereColorA = layer.rgb(a.actual()[mid], sea);
		}
		int lines = TICKS + 2;
		// Layout in pixels before scaling
		int height = 14 + 2 * ROW + 12 + lines * ROW + 6 + (Layers.ALL.size() + 2) * ROW + 6;
		float scale = Math.min(1f, maxHeight / (float) height);
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		g.fill(0, 0, WIDTH, height, BACK);
		int yy = 3;
		g.text(font, title, 4, yy, ACCENT);
		yy += ROW;
		g.text(font, subtitle, 4, yy, DIM);
		yy += ROW + 2;
		int colW = WIDTH / 2;
		g.text(font, Component.translatable("plannedworld.panel.plan"), 4, yy, TEXT);
		g.text(font, Component.translatable("plannedworld.panel.actual"), colW + 4, yy, TEXT);
		yy += ROW + 2;
		if (a == null) {
			g.text(font, Component.translatable("plannedworld.map.loading"), 4, yy, DIM);
			yy += lines * ROW;
		} else {
			for (int i = 0; i < TICKS; i++) {
				drawEntry(g, font, 4, yy, colW - 8, i < planCol.size() ? planCol.get(i) : "", i < planColors.size() ? planColors.get(i) : -1);
				drawEntry(g, font, colW + 4, yy, colW - 8, i < actualCol.size() ? actualCol.get(i) : "", i < actualColors.size() ? actualColors.get(i) : -1);
				yy += ROW;
			}
			g.fill(4, yy, WIDTH - 4, yy + 1, 0x60FFFFFF);
			yy += 2;
			g.text(font, Component.translatable("plannedworld.panel.here"), 4, yy, ACCENT);
			yy += ROW;
			drawEntry(g, font, 4, yy, colW - 8, hereP, hereColorP);
			drawEntry(g, font, colW + 4, yy, colW - 8, hereA, hereColorA);
			yy += ROW;
		}
		yy = height - 6 - (Layers.ALL.size() + 1) * ROW - 2;
		g.fill(4, yy - 2, WIDTH - 4, yy - 1, 0x60FFFFFF);
		g.text(font, Component.translatable("plannedworld.panel.position"), 4, yy, ACCENT);
		yy += ROW;
		for (int i = 0; i < Layers.ALL.size(); i++) {
			Layer l = Layers.ALL.get(i);
			String name = Component.translatable("plannedworld.layer." + l.id()).getString();
			String pv = "-";
			String av = "-";
			int swatch = -1;
			if (a != null) {
				int k = indexOf(a, l.id());
				if (k >= 0) {
					pv = l.categorical() ? categoryOf(l, a.centerPlan()[k]) : format(a.centerPlan()[k]);
					av = l.categorical() ? categoryOf(l, a.centerActual()[k]) : format(a.centerActual()[k]);
					swatch = l.rgb(a.centerActual()[k], sea);
				}
			}
			boolean current = l == layer;
			if (swatch >= 0) {
				g.fill(4, yy + 1, 10, yy + 8, 0xFF000000 | swatch);
			}
			g.text(font, name, 13, yy, current ? ACCENT : DIM);
			String value = pv.equals(av) ? av : pv + " > " + av;
			g.text(font, value, WIDTH - 4 - font.width(value), yy, current ? ACCENT : TEXT);
			yy += ROW;
		}
		g.pose().popMatrix();
	}

	private static int indexOf(AroundData a, String id) {
		for (int i = 0; i < a.ids().length; i++) {
			if (a.ids()[i].equals(id)) {
				return i;
			}
		}
		return -1;
	}

	private static String categoryOf(Layer layer, double v) {
		return Double.isNaN(v) ? "-" : shortName(layer.categoryName((int) Math.round(v)));
	}

	private static void drawEntry(GuiGraphicsExtractor g, Font font, int x, int y, int width, String text, int rgb) {
		if (rgb >= 0) {
			g.fill(x, y + 1, x + 7, y + 8, 0xFF000000 | rgb);
		}
		String t = text;
		while (font.width(t) > width - 10 && t.length() > 1) {
			t = t.substring(0, t.length() - 1);
		}
		g.text(font, t, x + 10, y, TEXT);
	}

	/**
	 * Entries of one column. Continuous: ten values from the largest to the smallest value in the area (equal steps).
	 * Categories: the most frequent ones with their share.
	 */
	private static void column(Layer layer, float[] grid, int sea, List<String> texts, List<Integer> colors) {
		if (layer.categorical()) {
			int[] count = new int[layer.categories().size()];
			int total = 0;
			for (float f : grid) {
				if (!Float.isNaN(f)) {
					int id = Math.round(f);
					if (id >= 0 && id < count.length) {
						count[id]++;
						total++;
					}
				}
			}
			List<Integer> order = new ArrayList<>();
			for (int i = 0; i < count.length; i++) {
				if (count[i] > 0) {
					order.add(i);
				}
			}
			order.sort((p, q) -> Integer.compare(count[q], count[p]));
			for (int i = 0; i < Math.min(TICKS, order.size()); i++) {
				int id = order.get(i);
				texts.add(String.format(Locale.ROOT, "%d%% %s", Math.round(100.0 * count[id] / total), shortName(layer.categoryName(id))));
				colors.add(layer.rgb(id, sea));
			}
			return;
		}
		double min = Double.POSITIVE_INFINITY;
		double max = Double.NEGATIVE_INFINITY;
		for (float f : grid) {
			if (!Float.isNaN(f)) {
				min = Math.min(min, f);
				max = Math.max(max, f);
			}
		}
		if (min > max) {
			return;
		}
		for (int i = 0; i < TICKS; i++) {
			double v = max - (max - min) * i / (TICKS - 1);
			texts.add(format(v));
			colors.add(layer.rgb(v, sea));
		}
	}
}
