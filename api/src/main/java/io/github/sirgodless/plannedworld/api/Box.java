package io.github.sirgodless.plannedworld.api;

/** Rechteck in Blockkoordinaten (x und z), Grenzen eingeschlossen. */
public record Box(double minX, double minZ, double maxX, double maxZ) {

	public Box {
		if (!(minX <= maxX) || !(minZ <= maxZ)) {
			throw new IllegalArgumentException("Ungueltige Box");
		}
	}

	public boolean intersects(Box o) {
		return minX <= o.maxX && maxX >= o.minX && minZ <= o.maxZ && maxZ >= o.minZ;
	}

	public boolean contains(double x, double z) {
		return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
	}

	public Box union(Box o) {
		return new Box(Math.min(minX, o.minX), Math.min(minZ, o.minZ), Math.max(maxX, o.maxX), Math.max(maxZ, o.maxZ));
	}

	public Box expand(double d) {
		return new Box(minX - d, minZ - d, maxX + d, maxZ + d);
	}
}
