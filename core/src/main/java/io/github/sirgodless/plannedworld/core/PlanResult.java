package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import java.util.List;
import java.util.Map;

/** Result of a plan run: fields, messages, order of the stages and the index. */
public record PlanResult(
		Map<Id, TiledField> fields,
		List<Message> messages,
		List<Id> stageOrder,
		GridIndex index,
		String documentChecksum) {

	/** SHA-256 over all field checksums in field ID order. */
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
