package io.github.sirgodless.plannedworld.api.field;

/**
 * How a feature type reacts to a claim that affects it. {@code WARN}: it stays, with a warning (default).
 * {@code SKIP}: generated features are not built ("not generated"), hand-placed ones stay with a warning.
 * Further responses (reroute, bridge or tunnel, trim) come with the random mode.
 */
public enum ClaimResponse { WARN, SKIP }
