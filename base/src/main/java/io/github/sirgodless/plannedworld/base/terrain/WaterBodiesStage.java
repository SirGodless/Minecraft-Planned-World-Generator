package io.github.sirgodless.plannedworld.base.terrain;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.base.shape.ShapeStage;
import java.util.Set;

/**
 * Analysis stage (design doc, section 6): finds the connected bodies of water (rivers, lakes, sea) and publishes their
 * area per cell, so that conditions such as "near water" can use it. A coarse cell counts as water if one of five
 * sample points lies below a water level; cells are connected over their edges. The stage sees the terrain
 * after the shaping of the features and before the plots.
 */
public final class WaterBodiesStage implements Stage {

	static final Id ID = new Id("plannedworld", "water_bodies");

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> observesFields() {
		return Set.of(StandardFields.HEIGHT, StandardFields.TERRAIN_TARGET, StandardFields.TERRAIN_WEIGHT, StandardFields.WATER_LEVEL);
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(StandardFields.WATER_BODY_AREA);
	}

	@Override
	public Set<Id> runsAfter() {
		return Set.of(ShapeStage.ID);
	}

	@Override
	public void run(StageContext ctx) {
		FieldGrid area = ctx.field(StandardFields.WATER_BODY_AREA);
		Terrain terrain = new Terrain(ctx.field(StandardFields.HEIGHT), ctx.field(StandardFields.TERRAIN_TARGET),
				ctx.field(StandardFields.TERRAIN_WEIGHT), ctx.field(StandardFields.WATER_LEVEL), ctx.document().dimensions().seaLevel());
		int n = area.cellsPerSide();
		int cell = area.cellBlocks();
		double half = ctx.worldSize() / 2.0;
		boolean[] wet = new boolean[n * n];
		double q = cell / 4.0;
		double[] dx = {0, -q, q, -q, q};
		double[] dz = {0, -q, -q, q, q};
		for (int cz = 0; cz < n; cz++) {
			double z = -half + (cz + 0.5) * cell;
			for (int cx = 0; cx < n; cx++) {
				double x = -half + (cx + 0.5) * cell;
				for (int k = 0; k < 5; k++) {
					if (terrain.underwater(x + dx[k], z + dz[k])) {
						wet[cz * n + cx] = true;
						break;
					}
				}
			}
		}
		int[] parent = new int[n * n];
		for (int i = 0; i < parent.length; i++) {
			parent[i] = i;
		}
		for (int cz = 0; cz < n; cz++) {
			for (int cx = 0; cx < n; cx++) {
				int i = cz * n + cx;
				if (!wet[i]) {
					continue;
				}
				if (cx > 0 && wet[i - 1]) {
					union(parent, i, i - 1);
				}
				if (cz > 0 && wet[i - n]) {
					union(parent, i, i - n);
				}
			}
		}
		int[] count = new int[n * n];
		for (int i = 0; i < parent.length; i++) {
			if (wet[i]) {
				count[find(parent, i)]++;
			}
		}
		double cellArea = (double) cell * cell;
		for (int cz = 0; cz < n; cz++) {
			for (int cx = 0; cx < n; cx++) {
				int i = cz * n + cx;
				if (wet[i]) {
					area.set(cx, cz, count[find(parent, i)] * cellArea);
				}
			}
		}
	}

	private static int find(int[] parent, int i) {
		while (parent[i] != i) {
			parent[i] = parent[parent[i]];
			i = parent[i];
		}
		return i;
	}

	private static void union(int[] parent, int a, int b) {
		int ra = find(parent, a);
		int rb = find(parent, b);
		if (ra != rb) {
			// the smaller index becomes the root: deterministic
			if (ra < rb) {
				parent[rb] = ra;
			} else {
				parent[ra] = rb;
			}
		}
	}
}
