package io.github.sirgodless.plannedworld.planner.render;

import io.github.sirgodless.plannedworld.planner.Plan;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.Map;

/**
 * Zeichnet einen Plan als Bild: Biome mit Schummerung, Meer nach Tiefe, Seen, Fluesse, Strassen, Querungen und Siedlungen.
 * Ohne Kantenglaettung, damit dieselbe Eingabe auf jeder Maschine dieselben Pixel ergibt.
 */
public final class PlanRenderer {

	private static final Map<String, Integer> COLORS = Map.ofEntries(
			Map.entry("minecraft:plains", 0x8DB360),
			Map.entry("minecraft:forest", 0x4F7F3A),
			Map.entry("minecraft:dark_forest", 0x2F5A2A),
			Map.entry("minecraft:taiga", 0x5E8A6A),
			Map.entry("minecraft:snowy_taiga", 0x9FB8B0),
			Map.entry("minecraft:snowy_plains", 0xEAF1F5),
			Map.entry("minecraft:savanna", 0xB8B25A),
			Map.entry("minecraft:desert", 0xE3D08A),
			Map.entry("minecraft:badlands", 0xC77A4A),
			Map.entry("minecraft:jungle", 0x2E8B3A),
			Map.entry("minecraft:swamp", 0x5C7A55),
			Map.entry("minecraft:windswept_hills", 0x8C9482),
			Map.entry("minecraft:snowy_slopes", 0xD6E2E8),
			Map.entry("minecraft:stony_peaks", 0x9A9A9A),
			Map.entry("minecraft:frozen_peaks", 0xF4F8FB),
			Map.entry("minecraft:beach", 0xE8DDA6),
			Map.entry("minecraft:snowy_beach", 0xE8EEF0),
			Map.entry("minecraft:ocean", 0x2F5FA8),
			Map.entry("minecraft:deep_ocean", 0x1B3C78),
			Map.entry("minecraft:frozen_ocean", 0x7FA8C8),
			Map.entry("minecraft:warm_ocean", 0x2F8FB8));

	private PlanRenderer() {
	}

	/** @param pixels Kantenlaenge des Bildes, 0 fuer eine Zelle je Pixel */
	public static BufferedImage render(Plan plan, int pixels) {
		int n = plan.gridSize();
		int outSize = pixels <= 0 ? n : pixels;
		// Doppelte Aufloesung und anschliessende Mittelung: weiche Kanten ohne Kantenglaettung des Zeichners (rein ganzzahlig, deterministisch)
		final int ss = 2;
		int size = outSize * ss;
		double scale = (double) size / n;
		double cell = plan.cellSizeBlocks();
		List<String> ids = plan.biomeIds();
		int[] base = new int[ids.size()];
		for (int i = 0; i < base.length; i++) {
			base[i] = COLORS.getOrDefault(ids.get(i), 0xFF00FF);
		}
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
		float sea = plan.config().seaLevel();
		for (int py = 0; py < size; py++) {
			int cz = Math.min(n - 1, (int) (py / scale));
			for (int px = 0; px < size; px++) {
				int cx = Math.min(n - 1, (int) (px / scale));
				int flags = plan.flagsCell(cx, cz);
				float h = plan.heightCell(cx, cz);
				int rgb;
				if ((flags & Plan.FLAG_OCEAN) != 0) {
					double depth = Math.min(1.0, Math.max(0.0, (sea - h) / 45.0));
					rgb = mix(0x3F78C8, 0x16346E, depth);
				} else if ((flags & Plan.FLAG_LAKE) != 0) {
					rgb = 0x3F8FD8;
				} else {
					rgb = shade(base[plan.biomeIndexCell(cx, cz)], hillshade(plan, cx, cz, cell));
				}
				img.setRGB(px, py, rgb);
			}
		}
		Graphics2D g = img.createGraphics();
		try {
			double toPx = scale / cell;
			for (Plan.River r : plan.rivers()) {
				double[] x = r.x();
				double[] z = r.z();
				for (int i = 0; i + 1 < x.length; i++) {
					float w = (float) Math.max(1.0 * ss, r.width()[i] * toPx);
					g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
					g.setColor(new Color(0x2F6FCC));
					g.drawLine((int) Math.round(x[i] * toPx), (int) Math.round(z[i] * toPx), (int) Math.round(x[i + 1] * toPx), (int) Math.round(z[i + 1] * toPx));
				}
			}
			for (Plan.Road r : plan.roads()) {
				Path2D.Double path = new Path2D.Double();
				for (int i = 0; i < r.x().length; i++) {
					double px = r.x()[i] * toPx;
					double pz = r.z()[i] * toPx;
					if (i == 0) {
						path.moveTo(px, pz);
					} else {
						path.lineTo(px, pz);
					}
				}
				g.setStroke(new BasicStroke((r.roadClass() == Plan.RoadClass.MAIN ? 2.2f : 1.4f) * ss, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(r.roadClass() == Plan.RoadClass.MAIN ? new Color(0x6B3E1E) : new Color(0x9A6A3A));
				g.draw(path);
			}
			for (Plan.Crossing c : plan.crossings()) {
				int px = (int) Math.round(c.x() * toPx);
				int pz = (int) Math.round(c.z() * toPx);
				g.setColor(switch (c.type()) {
					case FORD -> new Color(0xFFE066);
					case SIMPLE_BRIDGE -> new Color(0xFFFFFF);
					case ARCH_BRIDGE -> new Color(0xFF8A00);
				});
				g.fillRect(px - 2 * ss, pz - 2 * ss, 5 * ss, 5 * ss);
				g.setColor(Color.BLACK);
				g.setStroke(new BasicStroke(ss));
				g.drawRect(px - 2 * ss, pz - 2 * ss, 4 * ss, 4 * ss);
			}
			for (Plan.Settlement s : plan.settlements()) {
				int px = (int) Math.round(s.x() * toPx);
				int pz = (int) Math.round(s.z() * toPx);
				int rad = (2 + s.size() * 2) * ss;
				g.setColor(Color.WHITE);
				g.fillOval(px - rad - ss, pz - rad - ss, 2 * rad + 2 * ss, 2 * rad + 2 * ss);
				g.setColor(new Color(0xD02020));
				g.fillOval(px - rad, pz - rad, 2 * rad, 2 * rad);
			}
		} finally {
			g.dispose();
		}
		return downsample(img, ss);
	}

	/** Mittelt jeweils ss x ss Pixel (ganzzahlig, gerundet). */
	private static BufferedImage downsample(BufferedImage big, int ss) {
		int outSize = big.getWidth() / ss;
		BufferedImage out = new BufferedImage(outSize, outSize, BufferedImage.TYPE_INT_RGB);
		int area = ss * ss;
		for (int y = 0; y < outSize; y++) {
			for (int x = 0; x < outSize; x++) {
				int r = 0;
				int gr = 0;
				int b = 0;
				for (int dy = 0; dy < ss; dy++) {
					for (int dx = 0; dx < ss; dx++) {
						int rgb = big.getRGB(x * ss + dx, y * ss + dy);
						r += (rgb >> 16) & 0xFF;
						gr += (rgb >> 8) & 0xFF;
						b += rgb & 0xFF;
					}
				}
				out.setRGB(x, y, (((r + area / 2) / area) << 16) | (((gr + area / 2) / area) << 8) | ((b + area / 2) / area));
			}
		}
		return out;
	}

	private static double hillshade(Plan plan, int cx, int cz, double cell) {
		int n = plan.gridSize();
		int x0 = Math.max(cx - 1, 0);
		int z0 = Math.max(cz - 1, 0);
		int x1 = Math.min(cx + 1, n - 1);
		int z1 = Math.min(cz + 1, n - 1);
		double dh = (plan.heightCell(x0, z0) - plan.heightCell(x1, z1)) / (Math.max(1, x1 - x0) * cell * 1.4142);
		return Math.min(1.35, Math.max(0.55, 1.0 + 2.2 * dh));
	}

	private static int shade(int rgb, double f) {
		int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * f);
		int gg = (int) Math.min(255, ((rgb >> 8) & 0xFF) * f);
		int b = (int) Math.min(255, (rgb & 0xFF) * f);
		return (r << 16) | (gg << 8) | b;
	}

	private static int mix(int a, int b, double t) {
		int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
