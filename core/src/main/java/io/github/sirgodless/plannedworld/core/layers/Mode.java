package io.github.sirgodless.plannedworld.core.layers;

/** Which value of a layer is meant: the one stored in the plan or the one the terrain really uses. */
public enum Mode {
	/** The value as the plan stores it (field value, before blending with the features and before the fine noise). */
	PLAN,
	/** The value that is really used, after blending with the features and including the fine noise. */
	ACTUAL
}
