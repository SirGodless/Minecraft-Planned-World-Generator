package io.github.sirgodless.plannedworld.planner;

import java.util.Arrays;

/** Binaerer Min-Heap fuer {@code long}. Schluessel in den oberen 32 Bit (nichtnegative Gleitkommazahl als Bits), Index in den unteren. */
final class LongHeap {

	private long[] data;
	private int size;

	LongHeap(int capacity) {
		data = new long[Math.max(16, capacity)];
	}

	static long key(float priority, int index) {
		return ((long) Float.floatToIntBits(priority) << 32) | (index & 0xFFFFFFFFL);
	}

	static int index(long entry) {
		return (int) entry;
	}

	boolean isEmpty() {
		return size == 0;
	}

	void clear() {
		size = 0;
	}

	void push(long v) {
		if (size == data.length) {
			data = Arrays.copyOf(data, size * 2);
		}
		int i = size++;
		while (i > 0) {
			int parent = (i - 1) >>> 1;
			if (data[parent] <= v) {
				break;
			}
			data[i] = data[parent];
			i = parent;
		}
		data[i] = v;
	}

	long pop() {
		long top = data[0];
		long last = data[--size];
		if (size > 0) {
			int i = 0;
			int half = size >>> 1;
			while (i < half) {
				int child = 2 * i + 1;
				if (child + 1 < size && data[child + 1] < data[child]) {
					child++;
				}
				if (data[child] >= last) {
					break;
				}
				data[i] = data[child];
				i = child;
			}
			data[i] = last;
		}
		return top;
	}
}
