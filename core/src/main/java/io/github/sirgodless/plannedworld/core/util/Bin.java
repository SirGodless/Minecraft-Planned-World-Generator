package io.github.sirgodless.plannedworld.core.util;

import io.github.sirgodless.plannedworld.core.document.DocumentFormatException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Read and write helpers for the binary format (big endian, LEB128 for integers). */
public final class Bin {

	private Bin() {
	}

	public static final class Writer {
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();

		public void u8(int v) {
			out.write(v);
		}

		public void varint(long v) {
			while ((v & ~0x7FL) != 0) {
				out.write((int) ((v & 0x7F) | 0x80));
				v >>>= 7;
			}
			out.write((int) v);
		}

		public void zigzag(long v) {
			varint((v << 1) ^ (v >> 63));
		}

		public void i64(long v) {
			for (int s = 56; s >= 0; s -= 8) {
				out.write((int) (v >>> s));
			}
		}

		public void f64(double v) {
			i64(Double.doubleToRawLongBits(v));
		}

		public void string(String s) {
			byte[] b = s.getBytes(StandardCharsets.UTF_8);
			varint(b.length);
			out.write(b, 0, b.length);
		}

		public void bytes(byte[] b) {
			out.write(b, 0, b.length);
		}

		/** Field: tag, length, content. */
		public void field(int tag, byte[] payload) {
			varint(tag);
			varint(payload.length);
			bytes(payload);
		}

		public byte[] toBytes() {
			return out.toByteArray();
		}
	}

	public static final class Reader {
		private final byte[] data;
		private int pos;
		private final int end;

		public Reader(byte[] data) {
			this(data, 0, data.length);
		}

		public Reader(byte[] data, int start, int end) {
			this.data = data;
			this.pos = start;
			this.end = end;
		}

		public boolean hasMore() {
			return pos < end;
		}

		public int remaining() {
			return end - pos;
		}

		public int u8() {
			need(1);
			return data[pos++] & 0xFF;
		}

		public long varint() {
			long result = 0;
			for (int shift = 0; shift < 70; shift += 7) {
				int b = u8();
				result |= (long) (b & 0x7F) << shift;
				if ((b & 0x80) == 0) {
					return result;
				}
			}
			throw new DocumentFormatException("Invalid integer");
		}

		public long zigzag() {
			long v = varint();
			return (v >>> 1) ^ -(v & 1);
		}

		/** Count or length that may be at most as large as the rest. */
		public int length() {
			long v = varint();
			if (v < 0 || v > remaining()) {
				throw new DocumentFormatException("Length exceeds the data: " + v);
			}
			return (int) v;
		}

		/** Number of elements that occupy at least {@code minBytes} bytes each. */
		public int count(int minBytes) {
			long v = varint();
			if (v < 0 || v * minBytes > remaining()) {
				throw new DocumentFormatException("Count exceeds the data: " + v);
			}
			return (int) v;
		}

		public long i64() {
			need(8);
			long v = 0;
			for (int i = 0; i < 8; i++) {
				v = (v << 8) | (data[pos++] & 0xFFL);
			}
			return v;
		}

		public double f64() {
			double d = Double.longBitsToDouble(i64());
			if (!Double.isFinite(d)) {
				throw new DocumentFormatException("Number not finite");
			}
			return d;
		}

		public String string() {
			int n = length();
			String s = new String(data, pos, n, StandardCharsets.UTF_8);
			pos += n;
			return s;
		}

		public byte[] bytes(int n) {
			need(n);
			byte[] b = java.util.Arrays.copyOfRange(data, pos, pos + n);
			pos += n;
			return b;
		}

		private void need(int n) {
			if (n < 0 || pos + n > end) {
				throw new DocumentFormatException("Unexpected end of data");
			}
		}
	}
}
