package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.ClaimResponse;
import io.github.sirgodless.plannedworld.api.ClaimSpec;
import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.FeatureType.GeometryKind;
import io.github.sirgodless.plannedworld.api.FeatureType.ParamSpec;
import io.github.sirgodless.plannedworld.api.Id;
import java.util.List;

/** Die Feature-Typen der Basis-Erweiterung: Huegel, See, Quelle, Fluss und Strasse. */
final class BaseFeatures {

	static final Id HILL = new Id("plannedworld", "hill");
	static final Id LAKE = new Id("plannedworld", "lake");
	static final Id SPRING = new Id("plannedworld", "spring");
	static final Id RIVER = new Id("plannedworld", "river");
	static final Id ROAD = new Id("plannedworld", "road");

	private BaseFeatures() {
	}

	static FeatureType hill() {
		return FeatureType.builder(HILL, GeometryKind.POINT)
				.influenceRadius(10).influenceFromParam("radius", 1)
				.tags("landform").category("landform").priority(40)
				.param(ParamSpec.number("radius", 10, 600, 150))
				.param(ParamSpec.number("height", -150, 300, 40))
				.claim(new ClaimSpec("water", 0, "radius", 0.6))
				.shaper(new HillShaper())
				.build();
	}

	static FeatureType lake() {
		return FeatureType.builder(LAKE, GeometryKind.POINT)
				.influenceRadius(120).influenceFromParam("radius", 1.5)
				.tags("water", "water_source", "water_sink").category("water").priority(30)
				.param(ParamSpec.number("radius", 3, 600, 40))
				.param(ParamSpec.number("depth", 1, 60, 6))
				.param(ParamSpec.number("bank_width", 1, 100, 8))
				.param(ParamSpec.number("irregularity", 0, 0.5, 0.25))
				.shaper(new PoolShaper())
				.build();
	}

	static FeatureType spring() {
		return FeatureType.builder(SPRING, GeometryKind.POINT)
				.influenceRadius(80).influenceFromParam("radius", 1.5)
				.tags("water", "water_source").category("water").priority(30)
				.param(ParamSpec.number("radius", 1, 20, 3))
				.param(ParamSpec.number("depth", 1, 10, 2))
				.param(ParamSpec.number("bank_width", 1, 30, 5))
				.param(ParamSpec.number("irregularity", 0, 0.5, 0.2))
				.shaper(new PoolShaper())
				.build();
	}

	static FeatureType river() {
		return FeatureType.builder(RIVER, GeometryKind.POLYLINE)
				.influenceRadius(160).influenceFromParam("width", 1)
				.tags("water").category("water").priority(20)
				.param(ParamSpec.number("width", 1, 200, 8))
				.param(ParamSpec.number("depth", 0.5, 30, 3))
				.param(ParamSpec.number("bank_width", 1, 60, 6))
				.param(ParamSpec.number("max_gradient", 0.02, 1, 0.12))
				.param(ParamSpec.number("max_fill", 0, 30, 6))
				.param(ParamSpec.number("max_cut", 1, 200, 30))
				.param(ParamSpec.number("anchor_distance", 1, 200, 30))
				.onClaim("water", ClaimResponse.WARN)
				.shaper(new RiverShaper())
				.build();
	}

	static FeatureType road() {
		return FeatureType.builder(ROAD, GeometryKind.POLYLINE)
				.influenceRadius(100).influenceFromParam("width", 1)
				.tags("road").category("transport").priority(10)
				.param(ParamSpec.number("width", 1, 40, 4))
				.param(ParamSpec.choice("surface", List.of("dirt_path", "gravel", "cobblestone"), "dirt_path"))
				.param(ParamSpec.number("max_grade", 0.05, 1, 0.3))
				.param(ParamSpec.number("bank_width", 1, 60, 5))
				.shaper(new RoadShaper())
				.build();
	}
}
