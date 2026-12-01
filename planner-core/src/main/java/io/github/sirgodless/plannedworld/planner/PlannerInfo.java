package io.github.sirgodless.plannedworld.planner;

/**
 * Metadaten des Planer-Kerns. Reines Java, keine Minecraft-Abhaengigkeit.
 *
 * <p>{@link #PLAN_FORMAT_VERSION} gehoert zur Identitaet einer Welt: aendert sich das Planformat,
 * ergibt derselbe Seed eine andere Welt. Deshalb steht sie auch im Einstellungs-Export.
 */
public final class PlannerInfo {

	/** Version des Planformats. Bei jeder Aenderung, die Plan-Ergebnisse veraendert, erhoehen. */
	public static final int PLAN_FORMAT_VERSION = 3;

	private PlannerInfo() {
	}
}
