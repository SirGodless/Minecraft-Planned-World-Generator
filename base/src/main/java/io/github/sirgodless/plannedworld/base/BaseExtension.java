package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Registry;
import io.github.sirgodless.plannedworld.api.StandardFields;

/**
 * Unsere eigene Basislandschaft als Erweiterung. Sie nutzt nur die oeffentliche API (Entwurf, Grundsatz 6).
 * Zunaechst sehr einfach: Hoehe und Feuchte aus Rauschen. Eine Welt darf ganz ohne Features auskommen.
 */
public final class BaseExtension implements Extension {

	public static final Id ID = new Id("plannedworld", "base");
	public static final Id HEIGHT = StandardFields.HEIGHT;
	public static final Id MOISTURE = StandardFields.MOISTURE;
	public static final Id TEMPERATURE = StandardFields.TEMPERATURE;

	/** Zellgroesse der groben Schicht in Bloecken (Entwurf, Abschnitt 12). */
	public static final int CELL_BLOCKS = 8;

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public String version() {
		return "0.2.0";
	}

	@Override
	public void register(Registry registry) {
		registry.field(new FieldDef(HEIGHT, CELL_BLOCKS, 0));
		registry.field(new FieldDef(MOISTURE, CELL_BLOCKS, 0.5));
		registry.field(new FieldDef(TEMPERATURE, CELL_BLOCKS, 0.5));
		registry.stage(new BaseFieldsStage());
		registry.stage(new ClimateStage());
	}
}
