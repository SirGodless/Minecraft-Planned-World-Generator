package io.github.sirgodless.plannedworld.debug;

import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shapes of the hologram debug view as plain data, without Minecraft classes: lines, labels and field tiles.
 * {@link HoloSpawner} turns them into display entities.
 */
public final class HoloModel {

	/** Colors of the view. The spawner maps each one to a block and a text color. */
	public enum Hue { GREEN, RED, YELLOW, CYAN, WHITE, ORANGE }

	public sealed interface Prim permits Line, Label, Tile {
	}

	/** Thin bar between two points. */
	public record Line(double x0, double y0, double z0, double x1, double y1, double z1, Hue hue, double thickness) implements Prim {
	}

	public record TextLine(String text, Hue hue) {
	}

	/** Text that always faces the viewer. */
	public record Label(double x, double y, double z, List<TextLine> lines) implements Prim {
	}

	/** Flat square of a field overlay; {@code step} is the index in the color ramp (0 low, {@link #RAMP} - 1 high). */
	public record Tile(double x, double y, double z, double size, int step) implements Prim {
	}

	public static final int RAMP = 6;

	/** Result of {@link #features}: the shapes and what was left out. */
	public record Result(List<Prim> prims, int features, int plots, boolean truncated) {
	}

	/** Surface height at a block column, so that lines follow the ground. */
	@FunctionalInterface
	public interface Ground {
		double at(double x, double z);
	}

	static final double SEGMENT = 8;
	private static final double LINE_LIFT = 1.5;
	private static final double BEAM_BASE = 10;
	private static final double BEAM_STEP = 6;

	private HoloModel() {
	}

	/**
	 * Outlines of all features that touch the square of {@code radius} blocks around the center: bounds, shape
	 * (point, line, polygon), plots, a beam and a label per feature.
	 */
	public static Result features(ResolvedPlan plan, List<Message> messages, double cx, double cz, int radius, Ground ground, int maxPrims) {
		Box window = new Box(cx - radius, cz - radius, cx + radius, cz + radius);
		Map<String, List<Message>> byFeature = new HashMap<>();
		for (Message m : messages) {
			byFeature.computeIfAbsent(m.featureId(), k -> new ArrayList<>()).add(m);
		}
		Builder b = new Builder(window, ground, maxPrims);
		List<double[]> labelSpots = new ArrayList<>();
		int features = 0;
		int plots = 0;
		for (ResolvedFeature r : plan.all()) {
			Box bounds = r.placed().bounds();
			if (!bounds.intersects(window)) {
				continue;
			}
			Geometry g = r.placed().geometry();
			features++;
			String id = r.placed().feature().id();
			List<Message> msgs = byFeature.getOrDefault(id, List.of());
			Hue hue = hueOf(r, msgs);
			b.rect(bounds, hue, 0.3);
			drawGeometry(b, g, Hue.WHITE);
			if (r.plot().isPresent()) {
				plots++;
				Plot p = r.plot().get();
				b.circle(p.x(), p.z(), p.radius(), Hue.CYAN, 0.25);
			}
			double[] spot = nearestPoint(g, cx, cz);
			if (window.contains(spot[0], spot[1])) {
				int stack = 0;
				for (double[] s : labelSpots) {
					if (Math.abs(s[0] - spot[0]) < 12 && Math.abs(s[1] - spot[1]) < 12) {
						stack++;
					}
				}
				labelSpots.add(spot);
				double gy = ground.at(spot[0], spot[1]);
				double h = BEAM_BASE + stack * BEAM_STEP;
				b.add(new Line(spot[0], gy, spot[1], spot[0], gy + h, spot[1], hue, 0.4));
				b.add(new Label(spot[0], gy + h + 1, spot[1], labelOf(r, msgs, hue)));
			}
			if (b.full()) {
				break;
			}
		}
		return new Result(List.copyOf(b.prims), features, plots, b.truncated);
	}

	/**
	 * Flat colored tiles for samples of one field; {@code values[i][j]} at {@code (x0 + i * step, z0 + j * step)}, NaN = no tile.
	 * The color ramp runs from {@code min} (blue) to {@code max} (red); values outside are clamped.
	 */
	public static List<Prim> tiles(double x0, double z0, int step, double[][] values, Ground ground, double min, double max) {
		List<Prim> out = new ArrayList<>();
		for (int i = 0; i < values.length; i++) {
			for (int j = 0; j < values[i].length; j++) {
				double v = values[i][j];
				if (Double.isNaN(v)) {
					continue;
				}
				int s = max > min ? (int) Math.max(0, Math.min(RAMP - 1, Math.floor((v - min) / (max - min) * RAMP))) : RAMP / 2;
				double x = x0 + i * step;
				double z = z0 + j * step;
				out.add(new Tile(x - step / 2.0, ground.at(x, z) + 0.2, z - step / 2.0, step, s));
			}
		}
		return out;
	}

	static Hue hueOf(ResolvedFeature r, List<Message> msgs) {
		if (!r.active()) {
			return Hue.RED;
		}
		for (Message m : msgs) {
			if (m.severity() != Message.Severity.NOT_GENERATED) {
				return Hue.YELLOW;
			}
		}
		return Hue.GREEN;
	}

	static List<TextLine> labelOf(ResolvedFeature r, List<Message> msgs, Hue hue) {
		List<TextLine> lines = new ArrayList<>();
		lines.add(new TextLine(r.placed().feature().id(), Hue.WHITE));
		lines.add(new TextLine(r.placed().feature().type().toString(), hue));
		StringBuilder state = new StringBuilder(r.active() ? "active" : "not generated");
		if (r.created()) {
			state.append(", created");
		} else if (r.placed().feature().origin().kind() == io.github.sirgodless.plannedworld.api.model.Feature.OriginKind.GENERATED) {
			state.append(", generated");
		}
		if (r.active() && r.weight() < 0.9995) {
			state.append(String.format(Locale.ROOT, ", weight %.2f", r.weight()));
		}
		lines.add(new TextLine(state.toString(), hue));
		int shown = 0;
		for (Message m : msgs) {
			if (shown++ == 3) {
				lines.add(new TextLine("...", Hue.YELLOW));
				break;
			}
			lines.add(new TextLine(m.text().key(), Hue.YELLOW));
		}
		return lines;
	}

	private static void drawGeometry(Builder b, Geometry g, Hue hue) {
		switch (g) {
			case Geometry.PointGeom p -> b.circle(p.x(), p.z(), 1.5, hue, 0.2);
			case Geometry.Polyline l -> {
				for (int i = 0; i + 1 < l.vertices().size(); i++) {
					Geometry.Vertex a = l.vertices().get(i);
					Geometry.Vertex c = l.vertices().get(i + 1);
					b.segment(a.x(), a.z(), c.x(), c.z(), hue, 0.25);
				}
			}
			case Geometry.Polygon pg -> {
				List<Geometry.PointGeom> ring = pg.ring();
				for (int i = 0; i < ring.size(); i++) {
					Geometry.PointGeom a = ring.get(i);
					Geometry.PointGeom c = ring.get((i + 1) % ring.size());
					b.segment(a.x(), a.z(), c.x(), c.z(), hue, 0.25);
				}
			}
		}
	}

	/** Point of the geometry (vertex) closest to the given position; place for the label. */
	static double[] nearestPoint(Geometry g, double cx, double cz) {
		List<double[]> pts = new ArrayList<>();
		switch (g) {
			case Geometry.PointGeom p -> pts.add(new double[] {p.x(), p.z()});
			case Geometry.Polyline l -> l.vertices().forEach(v -> pts.add(new double[] {v.x(), v.z()}));
			case Geometry.Polygon pg -> pg.ring().forEach(v -> pts.add(new double[] {v.x(), v.z()}));
		}
		double[] best = pts.get(0);
		double bestD = Double.MAX_VALUE;
		for (double[] p : pts) {
			double d = (p[0] - cx) * (p[0] - cx) + (p[1] - cz) * (p[1] - cz);
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	private static final class Builder {
		final Box window;
		final Ground ground;
		final int max;
		final List<Prim> prims = new ArrayList<>();
		boolean truncated;

		Builder(Box window, Ground ground, int max) {
			this.window = window;
			this.ground = ground;
			this.max = max;
		}

		boolean full() {
			return truncated;
		}

		void add(Prim p) {
			if (prims.size() >= max) {
				truncated = true;
				return;
			}
			prims.add(p);
		}

		void rect(Box box, Hue hue, double thick) {
			segment(box.minX(), box.minZ(), box.maxX(), box.minZ(), hue, thick);
			segment(box.maxX(), box.minZ(), box.maxX(), box.maxZ(), hue, thick);
			segment(box.maxX(), box.maxZ(), box.minX(), box.maxZ(), hue, thick);
			segment(box.minX(), box.maxZ(), box.minX(), box.minZ(), hue, thick);
		}

		void circle(double x, double z, double r, Hue hue, double thick) {
			int n = (int) Math.max(12, Math.min(48, Math.round(r * 1.5)));
			for (int i = 0; i < n; i++) {
				double a0 = 2 * Math.PI * i / n;
				double a1 = 2 * Math.PI * (i + 1) / n;
				segment(x + r * Math.cos(a0), z + r * Math.sin(a0), x + r * Math.cos(a1), z + r * Math.sin(a1), hue, thick);
			}
		}

		/** Line on the ground, cut into pieces of at most {@link #SEGMENT} blocks; pieces outside the window are skipped. */
		void segment(double x0, double z0, double x1, double z1, Hue hue, double thick) {
			double len = Math.hypot(x1 - x0, z1 - z0);
			int n = (int) Math.max(1, Math.min(20000, Math.ceil(len / SEGMENT)));
			for (int i = 0; i < n && !truncated; i++) {
				double t0 = (double) i / n;
				double t1 = (double) (i + 1) / n;
				double ax = x0 + (x1 - x0) * t0;
				double az = z0 + (z1 - z0) * t0;
				double bx = x0 + (x1 - x0) * t1;
				double bz = z0 + (z1 - z0) * t1;
				if (!window.contains((ax + bx) / 2, (az + bz) / 2)) {
					continue;
				}
				add(new Line(ax, ground.at(ax, az) + LINE_LIFT, az, bx, ground.at(bx, bz) + LINE_LIFT, bz, hue, thick));
			}
		}
	}
}
