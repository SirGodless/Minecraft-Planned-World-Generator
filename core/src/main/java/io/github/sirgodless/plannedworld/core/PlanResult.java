package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import java.util.List;
import java.util.Map;

/** Ergebnis eines Planlaufs: Felder, Meldungen, Reihenfolge der Stufen und der Index. */
public record PlanResult(
		Map<Id, TiledField> fields,
		List<Message> messages,
		List<Id> stageOrder,
		GridIndex index,
		String documentChecksum) {

	/** SHA-256 ueber alle Feldpruefsummen in Feld-ID-Reihenfolge. */
	public String fieldsChecksum() {
		try {
			java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
			for (Map.Entry<Id, TiledField> e : fields.entrySet()) {
				md.update(e.getValue().checksum().getBytes(java.nio.charset.StandardCharsets.UTF_8));
			}
			return java.util.HexFormat.of().formatHex(md.digest());
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
