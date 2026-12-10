package io.github.sirgodless.plannedworld.core.run;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import io.github.sirgodless.plannedworld.core.bake.TiledField;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import java.util.List;
import java.util.Map;

/** Result of a plan run: fields, messages, order of the stages, the index and the resolved plan (conditions, dependencies, plots). */
public record PlanResult(
		Map<Id, TiledField> fields,
		List<Message> messages,
		List<Id> stageOrder,
		GridIndex index,
		String documentChecksum,
		ResolvedPlan resolved) {

	/** SHA-256 over all field checksums in field ID order. */
	public String fieldsChecksum() {
		return fieldsChecksumExcept();
	}

	/** Like {@link #fieldsChecksum()} without the named fields (compares worlds before a field was added). */
	public String fieldsChecksumExcept(Id... excluded) {
		java.util.Set<Id> skip = java.util.Set.of(excluded);
		try {
			java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
			for (Map.Entry<Id, TiledField> e : fields.entrySet()) {
				if (skip.contains(e.getKey())) {
					continue;
				}
				md.update(e.getValue().checksum().getBytes(java.nio.charset.StandardCharsets.UTF_8));
			}
			return java.util.HexFormat.of().formatHex(md.digest());
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
