package io.github.sirgodless.plannedworld.core.condition;

import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;

/**
 * Terrain height without fine detail and the water level, read from the fields (see {@code ConditionContext}). Fields
 * that the extensions do not register may be {@code null}.
 */
public final class TerrainView {

	private final double seaLevel;
	private final FieldGrid height;
	private final FieldGrid target;
	private final FieldGrid weight;
	private final FieldGrid water;

	public TerrainView(double seaLevel, FieldGrid height, FieldGrid target, FieldGrid weight, FieldGrid water) {
		this.seaLevel = seaLevel;
		this.height = height;
		this.target = target;
		this.weight = weight;
		this.water = water;
	}

	public double ground(double x, double z) {
		double base = height == null ? 0 : height.sample(x, z);
		if (weight == null) {
			return base;
		}
		double w = weight.nearest(x, z);
		return w == 0 ? base : base * (1 - w) + target.nearest(x, z) * w;
	}

	public boolean underwater(double x, double z) {
		double wl = water == null ? StandardFields.NO_WATER : water.nearest(x, z);
		double level = wl == StandardFields.NO_WATER ? seaLevel : Math.max(seaLevel, wl);
		return Math.floor(ground(x, z)) < level;
	}
}
