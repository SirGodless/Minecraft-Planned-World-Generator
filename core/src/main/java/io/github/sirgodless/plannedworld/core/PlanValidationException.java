package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Message;
import java.util.List;

/** Das Dokument hat Fehler und ist nicht baubar. */
public final class PlanValidationException extends RuntimeException {

	private final List<Message> messages;

	public PlanValidationException(List<Message> messages) {
		super("Plan-Dokument ist nicht baubar: " + messages.stream()
				.filter(m -> m.severity() == Message.Severity.ERROR).count() + " Fehler");
		this.messages = List.copyOf(messages);
	}

	public List<Message> messages() {
		return messages;
	}
}
