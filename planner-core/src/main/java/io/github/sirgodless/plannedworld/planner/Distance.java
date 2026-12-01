package io.github.sirgodless.plannedworld.planner;

/** Abstand zu den naechsten Quellzellen (3-4-Chamfer), in Zellen. */
final class Distance {

	private Distance() {
	}

	static float[] transform(boolean[] source, int n) {
		final float inf = 1e9f;
		float[] d = new float[n * n];
		for (int i = 0; i < d.length; i++) {
			d[i] = source[i] ? 0f : inf;
		}
		final float orth = 1f;
		final float diag = 1.4142135f;
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int i = z * n + x;
				float v = d[i];
				if (x > 0) {
					v = Math.min(v, d[i - 1] + orth);
				}
				if (z > 0) {
					v = Math.min(v, d[i - n] + orth);
					if (x > 0) {
						v = Math.min(v, d[i - n - 1] + diag);
					}
					if (x < n - 1) {
						v = Math.min(v, d[i - n + 1] + diag);
					}
				}
				d[i] = v;
			}
		}
		for (int z = n - 1; z >= 0; z--) {
			for (int x = n - 1; x >= 0; x--) {
				int i = z * n + x;
				float v = d[i];
				if (x < n - 1) {
					v = Math.min(v, d[i + 1] + orth);
				}
				if (z < n - 1) {
					v = Math.min(v, d[i + n] + orth);
					if (x < n - 1) {
						v = Math.min(v, d[i + n + 1] + diag);
					}
					if (x > 0) {
						v = Math.min(v, d[i + n - 1] + diag);
					}
				}
				d[i] = v;
			}
		}
		return d;
	}
}
