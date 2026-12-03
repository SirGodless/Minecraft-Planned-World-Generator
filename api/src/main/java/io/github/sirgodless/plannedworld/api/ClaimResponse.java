package io.github.sirgodless.plannedworld.api;

/**
 * Wie ein Feature-Typ auf einen Anspruch reagiert, der es betrifft. {@code WARN}: bleibt, Warnung (Standard).
 * {@code SKIP}: Generierte Features werden nicht gebaut ("nicht erzeugt"), von Hand gesetzte bleiben mit Warnung.
 * Weitere Antworten (Umleiten, Bruecke oder Tunnel, Abschneiden) kommen mit dem Zufallsmodus.
 */
public enum ClaimResponse { WARN, SKIP }
