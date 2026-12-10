package io.github.sirgodless.plannedworld.core.util;

import java.util.Arrays;
import java.util.zip.CRC32;

/** CRC-32 as a file trailer: detects truncated and corrupted data. */
public final class Crc {

	private Crc() {
	}

	public static byte[] append(byte[] body) {
		long v = of(body, 0, body.length);
		byte[] out = Arrays.copyOf(body, body.length + 4);
		for (int i = 0; i < 4; i++) {
			out[body.length + i] = (byte) (v >>> (24 - 8 * i));
		}
		return out;
	}

	/** Checks the last 4 bytes against the rest. */
	public static boolean verify(byte[] data) {
		if (data.length < 4) {
			return false;
		}
		long stored = 0;
		for (int i = 0; i < 4; i++) {
			stored = (stored << 8) | (data[data.length - 4 + i] & 0xFF);
		}
		return stored == of(data, 0, data.length - 4);
	}

	public static long of(byte[] data, int off, int len) {
		CRC32 crc = new CRC32();
		crc.update(data, off, len);
		return crc.getValue();
	}
}
