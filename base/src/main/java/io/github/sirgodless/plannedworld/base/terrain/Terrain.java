package io.github.sirgodless.plannedworld.base.terrain;

import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;

/** Reads the ground and the water from the fields of the shape stage (without fine detail), as the terrain sampler sees them. */
final class Terrain {

	private final FieldGrid height;
	private final FieldGrid target;
	private final FieldGrid weight;
	private final FieldGrid water;
	private final double seaLevel;

	Terrain(FieldGrid height, FieldGrid target, FieldGrid weight, FieldGrid water, double seaLevel) {
		this.height = height;
		this.target = target;
		this.weight = weight;
		this.water = water;
		this.seaLevel = seaLevel;
	}

	double ground(double x, double z) {
		double base = height.sample(x, z);
		double w = weight.nearest(x, z);
		return w == 0 ? base : base * (1 - w) + target.nearest(x, z) * w;
	}

	/** Whether the surface block of the column lies below a water level (sea, river or lake). */
	boolean underwater(double x, double z) {
		double wl = water.nearest(x, z);
		double level = wl == StandardFields.NO_WATER ? seaLevel : Math.max(seaLevel, wl);
		return Math.floor(ground(x, z)) < level;
	}
}
