package io.github.sirgodless.plannedworld.core.bake;

import io.github.sirgodless.plannedworld.api.Message;
import java.nio.file.Path;
import java.util.List;

/** Result of a successful bake. */
public record BakeResult(Path dir, List<Message> messages, String documentChecksum, String fieldsChecksum) {
}
