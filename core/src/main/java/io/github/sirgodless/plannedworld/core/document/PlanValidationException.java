package io.github.sirgodless.plannedworld.core.document;

import io.github.sirgodless.plannedworld.api.Message;
import java.util.List;

/** The document has errors and cannot be built. */
public final class PlanValidationException extends RuntimeException {

	private final List<Message> messages;

	public PlanValidationException(List<Message> messages) {
		super("Plan document cannot be built: " + messages.stream()
				.filter(m -> m.severity() == Message.Severity.ERROR).count() + " errors");
		this.messages = List.copyOf(messages);
	}

	public List<Message> messages() {
		return messages;
	}
}
