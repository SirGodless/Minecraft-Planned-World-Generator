package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Message;
import java.nio.file.Path;
import java.util.List;

/** Ergebnis eines erfolgreichen Backens. */
public record BakeResult(Path dir, List<Message> messages, String documentChecksum, String fieldsChecksum) {
}
