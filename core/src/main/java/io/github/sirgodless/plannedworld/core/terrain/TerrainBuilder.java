package io.github.sirgodless.plannedworld.core.terrain;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.PlanDocument;

/**
 * Baut das Gelaende fuer beliebige Boxen, ohne Wissen ueber Chunks (Entwurf, Abschnitt 21). Eine Box
 * darf in beliebige Teile zerlegt werden, das Ergebnis ist gleich (Zerlegungstest).
 */
public final class TerrainBuilder {

	private static final int FILLER_DEPTH = 3;

	private final TerrainSampler sampler;
	private final int minY;

	public TerrainBuilder(TerrainSampler sampler, PlanDocument.Dimensions dims) {
		this.sampler = sampler;
		this.minY = dims.minY();
	}

	public TerrainSampler sampler() {
		return sampler;
	}

	/** Block tief unter der Oberflaeche. Haengt nur von y ab, daher gilt er fuer ganze Abschnitte. */
	public int deepBlock(int y) {
		if (y == minY) {
			return Blocks.BEDROCK;
		}
		return y < 0 ? Blocks.DEEPSLATE : Blocks.STONE;
	}

	/** Hoehe, bis zu der {@link #deepBlock} fuer die Spalte gilt (einschliesslich). */
	public int deepLimit(Column c) {
		return c.top() - FILLER_DEPTH - 1;
	}

	/** Gibt die Bloecke einer Spalte im Bereich {@code [y0, y1)} aus, von unten nach oben als Laeufe. */
	public void emit(Column c, int x, int z, int y0, int y1, ColumnSink sink) {
		int top = c.top();
		int deepTop = deepLimit(c);
		segment(sink, x, z, y0, y1, minY, minY + 1, Blocks.BEDROCK);
		segment(sink, x, z, y0, y1, minY + 1, Math.min(deepTop, -1) + 1, Blocks.DEEPSLATE);
		segment(sink, x, z, y0, y1, Math.max(minY + 1, 0), deepTop + 1, Blocks.STONE);
		segment(sink, x, z, y0, y1, Math.max(minY + 1, deepTop + 1), top, c.filler());
		segment(sink, x, z, y0, y1, top, top + 1, c.surface());
		int airStart = top + 1;
		if (c.underwater()) {
			segment(sink, x, z, y0, y1, top + 1, c.water(), Blocks.WATER);
			airStart = c.water();
		}
		segment(sink, x, z, y0, y1, airStart, y1, Blocks.AIR);
	}

	private static void segment(ColumnSink sink, int x, int z, int y0, int y1, int from, int to, int block) {
		int a = Math.max(from, y0);
		int b = Math.min(to, y1);
		if (a < b) {
			sink.run(x, z, a, b, block);
		}
	}

	/** Baut die Box {@code [x0, x1) x [z0, z1) x [y0, y1)}. */
	public void build(int x0, int z0, int x1, int z1, int y0, int y1, ColumnSink sink) {
		for (int z = z0; z < z1; z++) {
			for (int x = x0; x < x1; x++) {
				emit(sampler.column(x, z), x, z, y0, y1, sink);
			}
		}
	}
}
