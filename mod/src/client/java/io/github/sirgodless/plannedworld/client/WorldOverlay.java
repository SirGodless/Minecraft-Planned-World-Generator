package io.github.sirgodless.plannedworld.client;

import io.github.sirgodless.plannedworld.core.raster.MapFeature;
import io.github.sirgodless.plannedworld.core.raster.MapGeometry;
import io.github.sirgodless.plannedworld.core.raster.OverlayPath;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The 3D overlay: bounds, shapes, plots and labels of the plan features drawn into the world. Everything follows the
 * terrain (heights of the loaded chunks; where no chunk is loaded the line stays at the height of the player) and only
 * what is near the camera is drawn, within a budget of samples per frame. Drawing uses the vanilla gizmos (the same
 * lines as the debug renderers), so no render pipeline of our own is needed.
 */
final class WorldOverlay {

	/** Features whose bounds are farther away than this are not drawn. */
	static final double RANGE = 192;
	/** Labels are only written for features whose anchor is this near. */
	static final double LABEL_RANGE = 128;
	/** Distance between the samples of a line; the line follows the terrain from sample to sample. */
	private static final double STEP = 6;
	/** Upper limit of terrain samples per frame over all features. */
	private static final int MAX_SAMPLES = 4000;
	private static final int MAX_LABELS = 24;
	/** Height of one text row in blocks per unit of text scale (a glyph row is 9 font pixels, one pixel is scale/16 blocks, plus a gap). */
	private static final double LINE_HEIGHT = 0.8;
	/** Width of one character in blocks per unit of text scale (about 6 font pixels). */
	private static final double CHAR_WIDTH = 0.4;
	private static final int PLOT_SEGMENTS = 48;
	private static final float PILLAR_HEIGHT = 24;
	private static final int PLOT_COLOR = 0xFF55FFFF;
	private static final int SHAPE_COLOR = 0xFFFFFFFF;

	private static boolean enabled;

	private WorldOverlay() {
	}

	static boolean enabled() {
		return enabled;
	}

	/** Switches the overlay and returns the new state. */
	static boolean toggle() {
		enabled = !enabled;
		return enabled;
	}

	static void disable() {
		enabled = false;
	}

	static void render(LevelRenderContext ctx) {
		if (!enabled) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.player == null || MapClient.state() != MapClient.State.READY || level.dimension() != Level.OVERWORLD) {
			return;
		}
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		double fallbackY = mc.player.getY();
		int[] budget = {MAX_SAMPLES};
		List<Label> placed = new ArrayList<>();
		for (MapFeature f : MapClient.features()) {
			if (budget[0] <= 0) {
				break;
			}
			if (!OverlayPath.near(f, cam.x, cam.z, RANGE)) {
				continue;
			}
			int color = PlanMapScreen.statusColor(f.status());
			// Bounds, thin and see-through
			drawPath(level, OverlayPath.rectangle(f.minX(), f.minZ(), f.maxX(), f.maxZ()), true, cam, fallbackY, (color & 0xFFFFFF) | 0xA0000000, 2, budget);
			// The shape itself
			if (f.shapeKind() != MapFeature.ShapeKind.POINT) {
				drawPath(level, f.shape(), f.shapeKind() == MapFeature.ShapeKind.POLYGON, cam, fallbackY, color, 3, budget);
			}
			if (f.plot() != null) {
				MapFeature.MapPlot p = f.plot();
				drawPath(level, OverlayPath.circle(p.x(), p.z(), p.radius(), PLOT_SEGMENTS), true, cam, fallbackY, PLOT_COLOR, 3, budget);
			}
			// A pillar at the anchor, so a feature can be found from afar, and the label near it
			double[] a = MapGeometry.anchor(f);
			double ground = surface(level, a[0], a[1], fallbackY);
			double dist = Math.hypot(a[0] - cam.x, a[1] - cam.z);
			if (dist <= RANGE) {
				Gizmos.line(new Vec3(a[0], ground, a[1]), new Vec3(a[0], ground + PILLAR_HEIGHT, a[1]), color, 4);
			}
			if (dist <= LABEL_RANGE && placed.size() < MAX_LABELS) {
				float scale = (float) (0.4 + dist * 0.004);
				int row = freeLevel(placed, a[0], a[1], f.id().length(), scale);
				placed.add(new Label(a[0], a[1], f.id().length(), row));
				// Labels of features at the same spot (a village and its market) are stacked instead of written over each other
				double y = ground + PILLAR_HEIGHT + 1.5 + row * LINE_HEIGHT * scale;
				Gizmos.billboardText(f.id(), new Vec3(a[0], y, a[1]),
						TextGizmo.Style.forColorAndCentered(color).withScale(scale)).setAlwaysOnTop();
			}
		}
	}

	/** A label that is already placed: where, how many characters, and in which row of its stack. */
	private record Label(double x, double z, int chars, int level) {
	}

	/**
	 * Lowest row for a new label such that it does not overlap a placed label. Two labels overlap if their anchors are
	 * closer than their text widths allow (the same spot, or just a few blocks apart).
	 */
	static int freeLevel(List<Label> placed, double x, double z, int chars, float scale) {
		boolean[] used = new boolean[placed.size() + 1];
		for (Label l : placed) {
			double reach = CHAR_WIDTH * scale * Math.max(chars, l.chars());
			if (Math.hypot(x - l.x(), z - l.z()) < reach) {
				used[l.level()] = true;
			}
		}
		int level = 0;
		while (used[level]) {
			level++;
		}
		return level;
	}

	/** Draws a path as lines that follow the terrain. */
	private static void drawPath(ClientLevel level, float[] points, boolean closed, Vec3 cam, double fallbackY, int color, float width, int[] budget) {
		List<double[]> runs = OverlayPath.sample(points, closed, STEP, cam.x, cam.z, RANGE, Math.max(0, budget[0]));
		for (double[] run : runs) {
			budget[0] -= run.length / 2;
			Vec3 prev = null;
			for (int i = 0; i < run.length; i += 2) {
				Vec3 p = new Vec3(run[i], surface(level, run[i], run[i + 1], fallbackY), run[i + 1]);
				if (prev != null) {
					Gizmos.line(prev, p, color, width);
				}
				prev = p;
			}
		}
	}

	/** Height just above the surface at (x, z); {@code fallback} where the chunk is not loaded. */
	private static double surface(ClientLevel level, double x, double z, double fallback) {
		int bx = Mth.floor(x);
		int bz = Mth.floor(z);
		if (!level.hasChunk(bx >> 4, bz >> 4)) {
			return fallback;
		}
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz) + 0.1;
	}
}
