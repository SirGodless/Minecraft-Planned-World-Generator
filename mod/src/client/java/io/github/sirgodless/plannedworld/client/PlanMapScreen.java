package io.github.sirgodless.plannedworld.client;

import io.github.sirgodless.plannedworld.client.LayerClient.LayerTileKey;
import io.github.sirgodless.plannedworld.client.MapClient.TileKey;
import io.github.sirgodless.plannedworld.client.MapClient.TileTexture;
import io.github.sirgodless.plannedworld.core.layers.Layers;
import io.github.sirgodless.plannedworld.core.layers.Mode;
import io.github.sirgodless.plannedworld.core.raster.MapFeature;
import io.github.sirgodless.plannedworld.core.raster.MapGeometry;
import io.github.sirgodless.plannedworld.core.raster.PlanRaster;
import io.github.sirgodless.plannedworld.map.MapPayloads.TeleportRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Full screen map of the plan: terrain tiles from the server, the features on top. Drag with the left button, zoom with
 * the wheel, left click selects a feature, right click opens a menu (teleport, copy). Opened with {@code M}.
 */
public final class PlanMapScreen extends Screen {

	private static final double MIN_BPP = 0.25;
	private static final double MAX_BPP = 256;
	private static final int BACKGROUND = 0xFF101018;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int DIM = 0xFFB0B0B8;
	private static final int PANEL = 0xD0101018;
	private static final int CYAN = 0xFF55FFFF;
	private static final int WHITE_LINE = 0xFFFFFFFF;
	private static final int MENU_ROW = 12;

	// View: center in blocks and blocks per screen pixel. The values survive closing and opening the screen.
	private static double centerX;
	private static double centerZ;
	private static double blocksPerPixel = 2;
	private static boolean placed;

	private MapFeature selected;
	private boolean dragging;
	private double downX;
	private double downY;
	private int ticks;
	/** A click that started on the layer list: no drag, no selection. */
	private boolean listClick;

	/** Entry of the right click menu. */
	private record Entry(Component label, Runnable action) {
	}

	private List<Entry> menu = List.of();
	private int menuX;
	private int menuY;
	private int menuWidth;

	public PlanMapScreen() {
		super(Component.translatable("plannedworld.map.title"));
	}

	@Override
	protected void init() {
		if (!placed && minecraft.player != null) {
			centerX = minecraft.player.getX();
			centerZ = minecraft.player.getZ();
			placed = true;
		}
		MapClient.requestPlan();
	}

	@Override
	public boolean isPauseScreen() {
		// A paused singleplayer server would not answer the tile requests
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, width, height, BACKGROUND);
	}

	// --- coordinates ---

	private double toWorldX(double sx) {
		return centerX + (sx - width / 2.0) * blocksPerPixel;
	}

	private double toWorldZ(double sy) {
		return centerZ + (sy - height / 2.0) * blocksPerPixel;
	}

	private double toScreenX(double x) {
		return width / 2.0 + (x - centerX) / blocksPerPixel;
	}

	private double toScreenY(double z) {
		return height / 2.0 + (z - centerZ) / blocksPerPixel;
	}

	// --- tick: tile requests ---

	@Override
	public void tick() {
		ticks++;
		if (MapClient.state() == MapClient.State.READY && ticks % 3 == 0) {
			requestVisibleTiles();
			if (LayerClient.overlayOn()) {
				requestVisibleLayerTiles();
			}
		}
		if (MapClient.state() == MapClient.State.READY) {
			LayerClient.tick(minecraft);
		}
	}

	private int level() {
		return MapGeometry.levelFor(blocksPerPixel);
	}

	private void requestVisibleTiles() {
		int level = level();
		long span = (long) PlanRaster.TILE * PlanRaster.step(level);
		long half = MapClient.worldSize() / 2;
		long x0 = Math.max(-half, (long) Math.floor(toWorldX(0)));
		long x1 = Math.min(half - 1, (long) Math.floor(toWorldX(width)));
		long z0 = Math.max(-half, (long) Math.floor(toWorldZ(0)));
		long z1 = Math.min(half - 1, (long) Math.floor(toWorldZ(height)));
		if (x0 > x1 || z0 > z1) {
			return;
		}
		double cx = centerX;
		double cz = centerZ;
		List<TileKey> wanted = new ArrayList<>();
		for (long tz = Math.floorDiv(z0, span); tz <= Math.floorDiv(z1, span); tz++) {
			for (long tx = Math.floorDiv(x0, span); tx <= Math.floorDiv(x1, span); tx++) {
				wanted.add(new TileKey(level, (int) tx, (int) tz));
			}
		}
		// Coarse overview of the whole world first (a few tiles), so there is always something to show
		int top = PlanRaster.MAX_LEVEL;
		long topSpan = (long) PlanRaster.TILE * PlanRaster.step(top);
		for (long tz = Math.floorDiv(-half, topSpan); tz <= Math.floorDiv(half - 1, topSpan); tz++) {
			for (long tx = Math.floorDiv(-half, topSpan); tx <= Math.floorDiv(half - 1, topSpan); tx++) {
				MapClient.requestTile(new TileKey(top, (int) tx, (int) tz));
			}
		}
		// Nearest to the center first
		wanted.sort((a, b) -> Double.compare(dist(a, span, cx, cz), dist(b, span, cx, cz)));
		for (TileKey k : wanted) {
			MapClient.requestTile(k);
		}
	}

	private static double dist(TileKey k, long span, double cx, double cz) {
		return Math.hypot((k.tx() + 0.5) * span - cx, (k.tz() + 0.5) * span - cz);
	}

	// --- drawing ---

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		extractBackground(g, mouseX, mouseY, delta);
		MapClient.State state = MapClient.state();
		if (state != MapClient.State.READY) {
			String key = switch (state) {
				case DENIED -> "plannedworld.map.denied";
				case NO_PLAN -> "plannedworld.map.no_plan";
				case NO_RESOLUTION -> "plannedworld.map.no_resolution";
				default -> "plannedworld.map.loading";
			};
			g.centeredText(font, Component.translatable(key), width / 2, height / 2, TEXT);
			if (state == MapClient.State.LOADING && MapClient.expectedBlocks() > 0) {
				g.centeredText(font, Component.literal(MapClient.loadedBlocks() + " / " + MapClient.expectedBlocks()), width / 2, height / 2 + 12, DIM);
			}
			return;
		}
		drawTiles(g);
		if (LayerClient.overlayOn()) {
			drawLayerOverlay(g);
		}
		drawWorldBorder(g);
		drawFeatures(g, mouseX, mouseY);
		drawPlayer(g);
		drawHud(g, mouseX, mouseY);
		drawLayerList(g, mouseX, mouseY);
		if (LayerClient.panelVisible()) {
			FieldPanel.draw(g, font, width - 240, 18, height - 34);
		}
		if (menu.isEmpty()) {
			drawHover(g, mouseX, mouseY);
		} else {
			drawMenu(g, mouseX, mouseY);
		}
	}

	private void drawTiles(GuiGraphicsExtractor g) {
		int level = level();
		long span = (long) PlanRaster.TILE * PlanRaster.step(level);
		long half = MapClient.worldSize() / 2;
		long tx0 = Math.floorDiv(Math.max(-half, (long) Math.floor(toWorldX(0))), span);
		long tx1 = Math.floorDiv(Math.min(half - 1, (long) Math.floor(toWorldX(width))), span);
		long tz0 = Math.floorDiv(Math.max(-half, (long) Math.floor(toWorldZ(0))), span);
		long tz1 = Math.floorDiv(Math.min(half - 1, (long) Math.floor(toWorldZ(height))), span);
		for (long tz = tz0; tz <= tz1; tz++) {
			for (long tx = tx0; tx <= tx1; tx++) {
				int sx0 = (int) Math.round(toScreenX(tx * span));
				int sx1 = (int) Math.round(toScreenX((tx + 1) * span));
				int sy0 = (int) Math.round(toScreenY(tz * span));
				int sy1 = (int) Math.round(toScreenY((tz + 1) * span));
				drawTile(g, level, (int) tx, (int) tz, sx0, sy0, sx1, sy1);
			}
		}
	}

	/** Draws the tile, or the part of the nearest coarser tile that covers it while the real one is on its way. */
	private void drawTile(GuiGraphicsExtractor g, int level, int tx, int tz, int sx0, int sy0, int sx1, int sy1) {
		TileTexture t = MapClient.tile(new TileKey(level, tx, tz));
		if (t != null) {
			g.blit(t.id(), sx0, sy0, sx1, sy1, 0f, 1f, 0f, 1f);
			return;
		}
		for (int l = level + 1; l <= PlanRaster.MAX_LEVEL; l++) {
			int d = l - level;
			int ptx = Math.floorDiv(tx, 1 << d);
			int ptz = Math.floorDiv(tz, 1 << d);
			TileTexture p = MapClient.tile(new TileKey(l, ptx, ptz));
			if (p != null) {
				float n = 1 << d;
				float u0 = (tx - ptx * (1 << d)) / n;
				float v0 = (tz - ptz * (1 << d)) / n;
				g.blit(p.id(), sx0, sy0, sx1, sy1, u0, u0 + 1 / n, v0, v0 + 1 / n);
				return;
			}
		}
	}

	// --- layer overlay and list ---

	private void requestVisibleLayerTiles() {
		String layer = LayerClient.layer().id();
		Mode mode = LayerClient.overlayMode();
		int level = level();
		long span = (long) PlanRaster.TILE * PlanRaster.step(level);
		long half = MapClient.worldSize() / 2;
		long x0 = Math.max(-half, (long) Math.floor(toWorldX(0)));
		long x1 = Math.min(half - 1, (long) Math.floor(toWorldX(width)));
		long z0 = Math.max(-half, (long) Math.floor(toWorldZ(0)));
		long z1 = Math.min(half - 1, (long) Math.floor(toWorldZ(height)));
		if (x0 > x1 || z0 > z1) {
			return;
		}
		int top = PlanRaster.MAX_LEVEL;
		long topSpan = (long) PlanRaster.TILE * PlanRaster.step(top);
		for (long tz = Math.floorDiv(-half, topSpan); tz <= Math.floorDiv(half - 1, topSpan); tz++) {
			for (long tx = Math.floorDiv(-half, topSpan); tx <= Math.floorDiv(half - 1, topSpan); tx++) {
				LayerClient.requestTile(new LayerTileKey(layer, mode, top, (int) tx, (int) tz));
			}
		}
		List<LayerTileKey> wanted = new ArrayList<>();
		for (long tz = Math.floorDiv(z0, span); tz <= Math.floorDiv(z1, span); tz++) {
			for (long tx = Math.floorDiv(x0, span); tx <= Math.floorDiv(x1, span); tx++) {
				wanted.add(new LayerTileKey(layer, mode, level, (int) tx, (int) tz));
			}
		}
		double cx = centerX;
		double cz = centerZ;
		wanted.sort((a, b) -> Double.compare(Math.hypot((a.tx() + 0.5) * span - cx, (a.tz() + 0.5) * span - cz),
				Math.hypot((b.tx() + 0.5) * span - cx, (b.tz() + 0.5) * span - cz)));
		for (LayerTileKey k : wanted) {
			LayerClient.requestTile(k);
		}
	}

	private void drawLayerOverlay(GuiGraphicsExtractor g) {
		String layer = LayerClient.layer().id();
		Mode mode = LayerClient.overlayMode();
		int level = level();
		long span = (long) PlanRaster.TILE * PlanRaster.step(level);
		long half = MapClient.worldSize() / 2;
		long tx0 = Math.floorDiv(Math.max(-half, (long) Math.floor(toWorldX(0))), span);
		long tx1 = Math.floorDiv(Math.min(half - 1, (long) Math.floor(toWorldX(width))), span);
		long tz0 = Math.floorDiv(Math.max(-half, (long) Math.floor(toWorldZ(0))), span);
		long tz1 = Math.floorDiv(Math.min(half - 1, (long) Math.floor(toWorldZ(height))), span);
		for (long tz = tz0; tz <= tz1; tz++) {
			for (long tx = tx0; tx <= tx1; tx++) {
				int sx0 = (int) Math.round(toScreenX(tx * span));
				int sx1 = (int) Math.round(toScreenX((tx + 1) * span));
				int sy0 = (int) Math.round(toScreenY(tz * span));
				int sy1 = (int) Math.round(toScreenY((tz + 1) * span));
				Identifier id = LayerClient.tile(new LayerTileKey(layer, mode, level, (int) tx, (int) tz));
				if (id != null) {
					g.blit(id, sx0, sy0, sx1, sy1, 0f, 1f, 0f, 1f);
					continue;
				}
				// The real tile is on its way: show the part of the nearest coarser one
				for (int l = level + 1; l <= PlanRaster.MAX_LEVEL; l++) {
					int d = l - level;
					int ptx = Math.floorDiv((int) tx, 1 << d);
					int ptz = Math.floorDiv((int) tz, 1 << d);
					Identifier p = LayerClient.tile(new LayerTileKey(layer, mode, l, ptx, ptz));
					if (p != null) {
						float n = 1 << d;
						float u0 = ((int) tx - ptx * (1 << d)) / n;
						float v0 = ((int) tz - ptz * (1 << d)) / n;
						g.blit(p, sx0, sy0, sx1, sy1, u0, u0 + 1 / n, v0, v0 + 1 / n);
						break;
					}
				}
			}
		}
	}

	private static final int LIST_X = 4;
	private static final int LIST_Y = 18;
	private static final int LIST_W = 124;
	/** Rows of the list: title, off, the layers, then the two modes. */
	private static int listRows() {
		return 2 + Layers.ALL.size() + 2;
	}

	private int listRowHeight() {
		return Math.max(8, Math.min(11, (height - LIST_Y - 20) / listRows()));
	}

	private boolean inLayerList(double x, double y) {
		return x >= LIST_X && x < LIST_X + LIST_W && y >= LIST_Y && y < LIST_Y + listRows() * listRowHeight();
	}

	private void drawLayerList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int rh = listRowHeight();
		g.fill(LIST_X, LIST_Y, LIST_X + LIST_W, LIST_Y + listRows() * rh, PANEL);
		int y = LIST_Y;
		g.text(font, Component.translatable("plannedworld.map.layers"), LIST_X + 4, y + 1, TEXT);
		y += rh;
		listRow(g, y, rh, Component.translatable("plannedworld.map.layer_off").getString(), !LayerClient.overlayOn(), mouseX, mouseY);
		y += rh;
		for (int i = 0; i < Layers.ALL.size(); i++) {
			boolean on = LayerClient.overlayOn() && LayerClient.selectedIndex() == i;
			boolean current = LayerClient.selectedIndex() == i;
			listRow(g, y, rh, Component.translatable("plannedworld.layer." + Layers.ALL.get(i).id()).getString(), on, mouseX, mouseY, current);
			y += rh;
		}
		listRow(g, y, rh, Component.translatable("plannedworld.map.mode.plan").getString(), LayerClient.overlayMode() == Mode.PLAN, mouseX, mouseY);
		y += rh;
		listRow(g, y, rh, Component.translatable("plannedworld.map.mode.actual").getString(), LayerClient.overlayMode() == Mode.ACTUAL, mouseX, mouseY);
	}

	private void listRow(GuiGraphicsExtractor g, int y, int rh, String text, boolean on, int mouseX, int mouseY) {
		listRow(g, y, rh, text, on, mouseX, mouseY, on);
	}

	private void listRow(GuiGraphicsExtractor g, int y, int rh, String text, boolean on, int mouseX, int mouseY, boolean marked) {
		boolean hover = mouseX >= LIST_X && mouseX < LIST_X + LIST_W && mouseY >= y && mouseY < y + rh;
		if (hover) {
			g.fill(LIST_X, y, LIST_X + LIST_W, y + rh, 0x40FFFFFF);
		}
		g.text(font, (on ? "> " : "  ") + text, LIST_X + 4, y + 1, marked ? 0xFFFFD866 : TEXT);
	}

	/** Handles a click on the list; returns whether it hit a row. */
	private boolean clickLayerList(double x, double y) {
		if (!inLayerList(x, y)) {
			return false;
		}
		int row = (int) ((y - LIST_Y) / listRowHeight());
		int n = Layers.ALL.size();
		if (row == 1) {
			LayerClient.setOverlay(false);
		} else if (row >= 2 && row < 2 + n) {
			LayerClient.select(row - 2);
			LayerClient.setOverlay(true);
		} else if (row == 2 + n) {
			LayerClient.setOverlayMode(Mode.PLAN);
		} else if (row == 3 + n) {
			LayerClient.setOverlayMode(Mode.ACTUAL);
		}
		return true;
	}

	private void drawWorldBorder(GuiGraphicsExtractor g) {
		long half = MapClient.worldSize() / 2;
		int x0 = (int) Math.round(toScreenX(-half));
		int x1 = (int) Math.round(toScreenX(half));
		int y0 = (int) Math.round(toScreenY(-half));
		int y1 = (int) Math.round(toScreenY(half));
		g.outline(x0, y0, x1 - x0, y1 - y0, 0x99FFFFFF);
	}

	static int statusColor(MapFeature.Status s) {
		return switch (s) {
			case ACTIVE -> 0xFF55FF55;
			case WARNING -> 0xFFFFFF55;
			case NOT_GENERATED -> 0xFFFF5555;
		};
	}

	private static int withAlpha(int argb, int alpha) {
		return (alpha << 24) | (argb & 0xFFFFFF);
	}

	private void drawFeatures(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		double minX = toWorldX(0);
		double maxX = toWorldX(width);
		double minZ = toWorldZ(0);
		double maxZ = toWorldZ(height);
		List<int[]> labels = new ArrayList<>();
		boolean showLabels = blocksPerPixel <= 24;
		for (MapFeature f : MapClient.features()) {
			if (f.maxX() < minX || f.minX() > maxX || f.maxZ() < minZ || f.minZ() > maxZ) {
				continue;
			}
			int color = statusColor(f.status());
			boolean sel = f == selected;
			double sx0 = toScreenX(f.minX());
			double sx1 = toScreenX(f.maxX());
			double sy0 = toScreenY(f.minZ());
			double sy1 = toScreenY(f.maxZ());
			if (sx1 - sx0 < 4 && sy1 - sy0 < 4) {
				// Too small for outlines: a dot
				int cx = (int) Math.round((sx0 + sx1) / 2);
				int cy = (int) Math.round((sy0 + sy1) / 2);
				g.fill(cx - 2, cy - 2, cx + 2, cy + 2, color);
				g.outline(cx - 2, cy - 2, 4, 4, 0xFF000000);
				continue;
			}
			// Bounds
			g.outline((int) Math.round(sx0), (int) Math.round(sy0), (int) Math.round(sx1 - sx0), (int) Math.round(sy1 - sy0), withAlpha(color, sel ? 0xFF : 0x90));
			// Shape
			float[] s = f.shape();
			int shapeColor = sel ? 0xFFFFFFAA : WHITE_LINE;
			switch (f.shapeKind()) {
				case POINT -> {
					int px = (int) Math.round(toScreenX(s[0]));
					int py = (int) Math.round(toScreenY(s[1]));
					g.fill(px - 3, py - 3, px + 4, py + 4, color);
					g.outline(px - 3, py - 3, 7, 7, 0xFF000000);
				}
				case LINE -> {
					for (int i = 0; i + 3 < s.length; i += 2) {
						line(g, toScreenX(s[i]), toScreenY(s[i + 1]), toScreenX(s[i + 2]), toScreenY(s[i + 3]), shapeColor);
					}
				}
				case POLYGON -> {
					int n = s.length / 2;
					for (int i = 0; i < n; i++) {
						int j = (i + 1) % n;
						line(g, toScreenX(s[2 * i]), toScreenY(s[2 * i + 1]), toScreenX(s[2 * j]), toScreenY(s[2 * j + 1]), shapeColor);
					}
				}
			}
			// Plot
			if (f.plot() != null) {
				circle(g, toScreenX(f.plot().x()), toScreenY(f.plot().z()), f.plot().radius() / blocksPerPixel, CYAN);
			}
			if (showLabels) {
				double[] a = MapGeometry.anchor(f);
				drawLabel(g, f, (int) Math.round(toScreenX(a[0])), (int) Math.round(toScreenY(a[1])), color, labels);
			}
		}
	}

	private void drawLabel(GuiGraphicsExtractor g, MapFeature f, int x, int y, int color, List<int[]> placed) {
		String text = f.id();
		int w = font.width(text);
		int lx = x + 6;
		int ly = y - 4;
		if (lx + w < 0 || lx > width || ly + 9 < 0 || ly > height) {
			return;
		}
		for (int[] r : placed) {
			if (lx < r[0] + r[2] && lx + w > r[0] && ly < r[1] + r[3] && ly + 9 > r[1]) {
				return;
			}
		}
		placed.add(new int[] {lx, ly, w, 9});
		g.fill(lx - 1, ly - 1, lx + w + 1, ly + 9, 0x90000000);
		g.text(font, text, lx, ly, color);
	}

	private void drawPlayer(GuiGraphicsExtractor g) {
		if (minecraft.player == null) {
			return;
		}
		double sx = toScreenX(minecraft.player.getX());
		double sy = toScreenY(minecraft.player.getZ());
		if (sx < -8 || sx > width + 8 || sy < -8 || sy > height + 8) {
			return;
		}
		// Yaw 0 looks to +z (down on the map), 90 to -x
		double yaw = Math.toRadians(minecraft.player.getYRot());
		double dx = -Math.sin(yaw);
		double dz = Math.cos(yaw);
		line(g, sx, sy, sx + dx * 10, sy + dz * 10, 0xFFFF55FF);
		int x = (int) Math.round(sx);
		int y = (int) Math.round(sy);
		g.fill(x - 2, y - 2, x + 3, y + 3, 0xFFFF55FF);
		g.outline(x - 2, y - 2, 5, 5, 0xFF000000);
	}

	/** Thin line as a rotated rectangle, because the extractor has no line primitive. */
	private static void line(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, int color) {
		if ((x0 < -50 && x1 < -50) || (y0 < -50 && y1 < -50)) {
			return;
		}
		double dx = x1 - x0;
		double dy = y1 - y0;
		double len = Math.hypot(dx, dy);
		if (len < 1) {
			g.fill((int) Math.round(x0), (int) Math.round(y0), (int) Math.round(x0) + 1, (int) Math.round(y0) + 1, color);
			return;
		}
		if (len > 20000) {
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate((float) x0, (float) y0);
		g.pose().rotate((float) Math.atan2(dy, dx));
		g.fill(0, 0, (int) Math.ceil(len), 1, color);
		g.pose().popMatrix();
	}

	private static void circle(GuiGraphicsExtractor g, double cx, double cy, double r, int color) {
		if (r < 1.5) {
			g.fill((int) Math.round(cx) - 1, (int) Math.round(cy) - 1, (int) Math.round(cx) + 1, (int) Math.round(cy) + 1, color);
			return;
		}
		int n = (int) Math.max(12, Math.min(48, r / 2));
		double px = cx + r;
		double py = cy;
		for (int i = 1; i <= n; i++) {
			double a = 2 * Math.PI * i / n;
			double x = cx + r * Math.cos(a);
			double y = cy + r * Math.sin(a);
			line(g, px, py, x, y, color);
			px = x;
			py = y;
		}
	}

	private void drawHud(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		double wx = toWorldX(mouseX);
		double wz = toWorldZ(mouseY);
		g.fill(0, 0, width, 14, PANEL);
		g.text(font, title, 6, 3, TEXT);
		String info = String.format(Locale.ROOT, "x %d  z %d    %s %.2g    %s %d", (int) Math.floor(wx), (int) Math.floor(wz),
				Component.translatable("plannedworld.map.scale").getString(), blocksPerPixel,
				Component.translatable("plannedworld.map.features").getString(), MapClient.features().size());
		g.text(font, info, width - 6 - font.width(info), 3, DIM);
		String hint = Component.translatable("plannedworld.map.hint").getString();
		g.fill(0, height - 12, width, height, PANEL);
		g.text(font, hint, 6, height - 10, DIM);
		if (MapClient.pendingTiles() > 0) {
			String load = Component.translatable("plannedworld.map.tiles_loading", MapClient.pendingTiles()).getString();
			g.text(font, load, width - 6 - font.width(load), height - 10, DIM);
		}
		if (selected != null) {
			drawDetails(g, selected);
		}
	}

	private void drawDetails(GuiGraphicsExtractor g, MapFeature f) {
		List<Component> lines = details(f);
		int w = 0;
		for (Component c : lines) {
			w = Math.max(w, font.width(c));
		}
		int x = 6;
		int y = 20;
		g.fill(x - 3, y - 3, x + w + 3, y + lines.size() * 10 + 1, PANEL);
		g.outline(x - 3, y - 3, w + 6, lines.size() * 10 + 4, statusColor(f.status()));
		for (Component c : lines) {
			g.text(font, c, x, y, TEXT);
			y += 10;
		}
	}

	private List<Component> details(MapFeature f) {
		List<Component> out = new ArrayList<>();
		out.add(Component.literal(f.id()).withColor(0xFFFFFF));
		out.add(Component.literal(f.type()).withColor(0xB0B0B8));
		Component status = Component.translatable("plannedworld.map.status." + f.status().name().toLowerCase(Locale.ROOT)).withColor(statusColor(f.status()) & 0xFFFFFF);
		if (f.created()) {
			status = Component.empty().append(status).append(Component.literal(", ")).append(Component.translatable("plannedworld.map.created"));
		} else if (f.generated()) {
			status = Component.empty().append(status).append(Component.literal(", ")).append(Component.translatable("plannedworld.map.generated"));
		}
		out.add(status);
		if (f.weight() < 0.9995f) {
			out.add(Component.translatable("plannedworld.map.weight", String.format(Locale.ROOT, "%.2f", f.weight())).withColor(0xB0B0B8));
		}
		if (!f.parentId().isEmpty()) {
			out.add(Component.translatable("plannedworld.map.parent", f.parentId()).withColor(0xB0B0B8));
		}
		if (f.plot() != null) {
			out.add(Component.translatable("plannedworld.map.plot", f.plot().kind(), Math.round(f.plot().radius())).withColor(0x55FFFF));
		}
		double[] a = MapGeometry.anchor(f);
		out.add(Component.literal("x " + Math.round(a[0]) + "  z " + Math.round(a[1])).withColor(0xB0B0B8));
		for (String m : f.messages()) {
			out.add(Component.literal("! " + m).withColor(0xFFFF55));
		}
		return out;
	}

	private void drawHover(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (mouseY < 14 || mouseY > height - 12) {
			return;
		}
		List<MapFeature> at = MapGeometry.at(MapClient.features(), toWorldX(mouseX), toWorldZ(mouseY), 4 * blocksPerPixel);
		if (at.isEmpty()) {
			return;
		}
		MapFeature f = at.get(0);
		List<Component> lines = new ArrayList<>(details(f));
		if (at.size() > 1) {
			lines.add(Component.translatable("plannedworld.map.more", at.size() - 1).withColor(0x808088));
		}
		g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
	}

	// --- menu ---

	private void openMenu(int x, int y) {
		double wx = toWorldX(x);
		double wz = toWorldZ(y);
		int bx = (int) Math.floor(wx);
		int bz = (int) Math.floor(wz);
		long half = MapClient.worldSize() / 2;
		List<Entry> entries = new ArrayList<>();
		if (bx >= -half && bx < half && bz >= -half && bz < half) {
			entries.add(new Entry(Component.translatable("plannedworld.map.menu.teleport", bx, bz), () -> teleport(bx, bz)));
			entries.add(new Entry(Component.translatable("plannedworld.map.menu.copy_coordinates"), () -> copy(bx + " " + bz)));
		}
		List<MapFeature> at = MapGeometry.at(MapClient.features(), wx, wz, 4 * blocksPerPixel);
		for (int i = 0; i < Math.min(3, at.size()); i++) {
			MapFeature f = at.get(i);
			double[] a = MapGeometry.anchor(f);
			int ax = (int) Math.round(a[0]);
			int az = (int) Math.round(a[1]);
			entries.add(new Entry(Component.translatable("plannedworld.map.menu.teleport_to", f.id()), () -> teleport(ax, az)));
			entries.add(new Entry(Component.translatable("plannedworld.map.menu.select", f.id()), () -> selected = f));
			entries.add(new Entry(Component.translatable("plannedworld.map.menu.copy_id", f.id()), () -> copy(f.id())));
		}
		if (entries.isEmpty()) {
			return;
		}
		menu = entries;
		int w = 0;
		for (Entry e : entries) {
			w = Math.max(w, font.width(e.label()));
		}
		menuWidth = w + 10;
		menuX = Math.min(x, width - menuWidth - 2);
		menuY = Math.min(y, height - entries.size() * MENU_ROW - 2);
	}

	private void drawMenu(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int h = menu.size() * MENU_ROW;
		g.fill(menuX, menuY, menuX + menuWidth, menuY + h, 0xF0101018);
		g.outline(menuX, menuY, menuWidth, h, 0xFF808088);
		for (int i = 0; i < menu.size(); i++) {
			int y = menuY + i * MENU_ROW;
			boolean over = mouseX >= menuX && mouseX < menuX + menuWidth && mouseY >= y && mouseY < y + MENU_ROW;
			if (over) {
				g.fill(menuX + 1, y, menuX + menuWidth - 1, y + MENU_ROW, 0xFF303050);
			}
			g.text(font, menu.get(i).label(), menuX + 5, y + 2, TEXT);
		}
	}

	private int menuRowAt(double x, double y) {
		if (menu.isEmpty() || x < menuX || x >= menuX + menuWidth || y < menuY || y >= menuY + menu.size() * MENU_ROW) {
			return -1;
		}
		return (int) ((y - menuY) / MENU_ROW);
	}

	private void teleport(int x, int z) {
		ClientPlayNetworking.send(new TeleportRequest(x, z));
		onClose();
	}

	private void copy(String text) {
		minecraft.keyboardHandler.setClipboard(text);
	}

	// --- input ---
	// Mouse buttons are numbered differently in 26.3 (left 1, right 3): always compare with InputConstants.MOUSE_BUTTON_*.

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!menu.isEmpty()) {
			int row = menuRowAt(event.x(), event.y());
			List<Entry> m = menu;
			menu = List.of();
			if (row >= 0 && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				m.get(row).action().run();
			}
			return true;
		}
		if (MapClient.state() != MapClient.State.READY) {
			return super.mouseClicked(event, doubleClick);
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && clickLayerList(event.x(), event.y())) {
			listClick = true;
			return true;
		}
		if (inLayerList(event.x(), event.y())) {
			return true;
		}
		listClick = false;
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			openMenu((int) event.x(), (int) event.y());
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			downX = event.x();
			downY = event.y();
			dragging = false;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && !listClick && menu.isEmpty() && MapClient.state() == MapClient.State.READY) {
			if (!dragging && Math.hypot(event.x() - downX, event.y() - downY) > 3) {
				dragging = true;
			}
			if (dragging) {
				centerX -= dx * blocksPerPixel;
				centerZ -= dy * blocksPerPixel;
				clampCenter();
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && !listClick && !dragging && menu.isEmpty() && MapClient.state() == MapClient.State.READY
				&& event.y() >= 14 && event.y() <= height - 12) {
			List<MapFeature> at = MapGeometry.at(MapClient.features(), toWorldX(event.x()), toWorldZ(event.y()), 4 * blocksPerPixel);
			selected = at.isEmpty() ? null : at.get(0);
			return true;
		}
		dragging = false;
		listClick = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (MapClient.state() != MapClient.State.READY || scrollY == 0) {
			return super.mouseScrolled(x, y, scrollX, scrollY);
		}
		zoomAt(x, y, Math.pow(0.8, scrollY));
		return true;
	}

	private void zoomAt(double sx, double sy, double factor) {
		double wx = toWorldX(sx);
		double wz = toWorldZ(sy);
		blocksPerPixel = Math.max(MIN_BPP, Math.min(MAX_BPP, blocksPerPixel * factor));
		// Keep the point under the cursor where it is
		centerX = wx - (sx - width / 2.0) * blocksPerPixel;
		centerZ = wz - (sy - height / 2.0) * blocksPerPixel;
		clampCenter();
	}

	private void clampCenter() {
		double half = MapClient.worldSize() / 2.0;
		centerX = Math.max(-half, Math.min(half, centerX));
		centerZ = Math.max(-half, Math.min(half, centerZ));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE && !menu.isEmpty()) {
			menu = List.of();
			return true;
		}
		if (PlannedWorldClient.openMapKey().matches(event)) {
			onClose();
			return true;
		}
		// Layers and the side panel work here as well (the keys of the game are not read while a screen is open)
		if (PlannedWorldClient.nextLayerKey().matches(event)) {
			LayerClient.step(1);
			return true;
		}
		if (PlannedWorldClient.previousLayerKey().matches(event)) {
			LayerClient.step(-1);
			return true;
		}
		if (PlannedWorldClient.panelKey().matches(event)) {
			LayerClient.togglePanel();
			return true;
		}
		if (MapClient.state() == MapClient.State.READY) {
			double step = 40 * blocksPerPixel;
			switch (key) {
				case InputConstants.KEY_LEFT, InputConstants.KEY_A -> centerX -= step;
				case InputConstants.KEY_RIGHT, InputConstants.KEY_D -> centerX += step;
				case InputConstants.KEY_UP, InputConstants.KEY_W -> centerZ -= step;
				case InputConstants.KEY_DOWN, InputConstants.KEY_S -> centerZ += step;
				case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> zoomAt(width / 2.0, height / 2.0, 0.8);
				case InputConstants.KEY_MINUS -> zoomAt(width / 2.0, height / 2.0, 1.25);
				case InputConstants.KEY_C -> {
					if (minecraft.player != null) {
						centerX = minecraft.player.getX();
						centerZ = minecraft.player.getZ();
					}
				}
				default -> {
					return super.keyPressed(event);
				}
			}
			clampCenter();
			return true;
		}
		return super.keyPressed(event);
	}
}
