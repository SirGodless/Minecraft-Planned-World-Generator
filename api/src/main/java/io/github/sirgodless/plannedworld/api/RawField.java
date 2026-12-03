package io.github.sirgodless.plannedworld.api;

import java.util.Arrays;

/** Unbekanntes Feld aus einem Dokument. Bleibt beim Speichern erhalten (Entwurf, Abschnitt 3). */
public record RawField(int tag, byte[] data) {

	public RawField {
		data = data.clone();
	}

	@Override
	public byte[] data() {
		return data.clone();
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof RawField r && r.tag == tag && Arrays.equals(r.data, data);
	}

	@Override
	public int hashCode() {
		return 31 * tag + Arrays.hashCode(data);
	}

	@Override
	public String toString() {
		return "RawField[tag=" + tag + ", " + data.length + " Bytes]";
	}
}
