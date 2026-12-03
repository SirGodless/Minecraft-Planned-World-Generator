package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Contribution;
import io.github.sirgodless.plannedworld.api.ShapeContext;

/** Ufer von Gewaessern: Kamm auf Wasserhoehe, dann weicher Uebergang ins natuerliche Gelaende. */
final class Banks {

	/** Breite des Kamms direkt am Wasser in Bloecken. */
	static final double CREST = 2.0;

	private Banks() {
	}

	/**
	 * Beitrag einer Zelle am Ufer. {@code level} ist der Wasserspiegel (Wasser fuellt bis {@code level - 1}),
	 * {@code over} der Abstand hinter dem Kamm, {@code width} die Breite des Uebergangs. Der Kamm liegt auf
	 * {@code level - 1}, dadurch kann das Wasser nicht seitlich auslaufen. Auf niedrigem Gelaende ist der Kamm
	 * ein Damm, auf hohem eine Einkerbung. Weiter aussen kehrt das Feindetail zurueck (Gewicht faellt auf 0).
	 */
	static void bank(ShapeContext ctx, int x, int z, int level, double over, double width) {
		double u = over <= 0 ? 0 : over / width;
		if (u > 1) {
			return;
		}
		double g = ctx.groundHeight(x + 0.5, z + 0.5);
		double s = Corridor.smoothstep(u);
		double target = (level - 1) * (1 - s) + g * s;
		double w = u <= 0.55 ? 1 : 1 - Corridor.smoothstep((u - 0.55) / 0.45);
		ctx.contribute(x, z, Contribution.replace(target, w, u == 0 ? 1.0 : 0.3));
	}

	/** Beitrag einer Zelle im Wasser: Boden mit parabelfoermigem Querschnitt, Wasser bis {@code level - 1}. */
	static void channel(ShapeContext ctx, int x, int z, int level, double relative, double depth) {
		double bed = (level - 1) - depth * (1 - relative * relative);
		ctx.contribute(x, z, Contribution.replace(bed, 1, 1));
		if (ctx.protection(x, z) < 0.999) {
			ctx.setWater(x, z, level);
		}
	}
}
