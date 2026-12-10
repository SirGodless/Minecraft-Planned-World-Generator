package io.github.sirgodless.plannedworld.base.grid;

import java.util.Arrays;

/** Map from cell (x, z) to {@code (distance, position)}, open addressing and without objects per entry. */
public final class CellMap {

	public interface Visitor {
		void visit(int x, int z, double distance, double pos);
	}

	private long[] keys = new long[1 << 12];
	private double[] dist = new double[1 << 12];
	private double[] pos = new double[1 << 12];
	private boolean[] used = new boolean[1 << 12];
	private int size;

	private static long key(int x, int z) {
		return ((long) x << 32) | (z & 0xFFFFFFFFL);
	}

	private static int slot(long k, int mask) {
		long h = k * 0x9E3779B97F4A7C15L;
		return (int) (h >>> 32) & mask;
	}

	/** Keeps the smaller distance, with a tie the smaller position. */
	public void offer(int x, int z, double d, double p) {
		if (size * 2 >= keys.length) {
			grow();
		}
		long k = key(x, z);
		int mask = keys.length - 1;
		int i = slot(k, mask);
		while (used[i]) {
			if (keys[i] == k) {
				if (d < dist[i] || (d == dist[i] && p < pos[i])) {
					dist[i] = d;
					pos[i] = p;
				}
				return;
			}
			i = (i + 1) & mask;
		}
		used[i] = true;
		keys[i] = k;
		dist[i] = d;
		pos[i] = p;
		size++;
	}

	int size() {
		return size;
	}

	public void forEach(Visitor v) {
		for (int i = 0; i < keys.length; i++) {
			if (used[i]) {
				v.visit((int) (keys[i] >> 32), (int) keys[i], dist[i], pos[i]);
			}
		}
	}

	private void grow() {
		long[] ok = keys;
		double[] od = dist;
		double[] op = pos;
		boolean[] ou = used;
		int n = ok.length * 2;
		keys = new long[n];
		dist = new double[n];
		pos = new double[n];
		used = new boolean[n];
		size = 0;
		for (int i = 0; i < ok.length; i++) {
			if (ou[i]) {
				offer((int) (ok[i] >> 32), (int) ok[i], od[i], op[i]);
			}
		}
		Arrays.fill(ou, false);
	}
}
