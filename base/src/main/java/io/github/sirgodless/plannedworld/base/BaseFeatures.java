package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Blocks;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.field.ClaimResponse;
import io.github.sirgodless.plannedworld.api.model.ClaimSpec;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.FeatureType.GeometryKind;
import io.github.sirgodless.plannedworld.api.model.FeatureType.ParamSpec;
import io.github.sirgodless.plannedworld.api.model.Leveling;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.api.model.Tiers;
import io.github.sirgodless.plannedworld.api.model.WantSpec;
import io.github.sirgodless.plannedworld.base.settlement.PlotConditions;
import io.github.sirgodless.plannedworld.base.shape.HillShaper;
import io.github.sirgodless.plannedworld.base.shape.PoolShaper;
import io.github.sirgodless.plannedworld.base.shape.RiverShaper;
import io.github.sirgodless.plannedworld.base.shape.RoadShaper;
import java.util.List;

/** The feature types of the base extension: continent, hill, lake, spring, river, road and the first settlement (village, market, smith). */
public final class BaseFeatures {

	public static final Id CONTINENT = new Id("plannedworld", "continent");
	public static final Id PLAIN = new Id("plannedworld", "plain");
	public static final Id MOUNTAINS = new Id("plannedworld", "mountains");
	public static final Id PLATEAU = new Id("plannedworld", "plateau");
	public static final Id WATER_AREA = new Id("plannedworld", "water_area");
	public static final Id HILL = new Id("plannedworld", "hill");
	public static final Id LAKE = new Id("plannedworld", "lake");
	static final Id SPRING = new Id("plannedworld", "spring");
	static final Id RIVER = new Id("plannedworld", "river");
	static final Id ROAD = new Id("plannedworld", "road");
	public static final Id VILLAGE = new Id("plannedworld", "village");
	static final Id MARKET = new Id("plannedworld", "market");
	public static final Id SMITH = new Id("plannedworld", "smith");
	static final Id MARKET_PLOT = new Id("plannedworld", "market_plot");
	static final Id SMITH_PLOT = new Id("plannedworld", "smith_plot");

	private BaseFeatures() {
	}

	/** Land mass: the polygon is the coast. The distance to it shapes the base height (terrain redesign, section 8a). */
	static FeatureType continent() {
		return FeatureType.builder(CONTINENT, GeometryKind.POLYGON)
				.tags("continent", "land").category("continent").priority(100)
				.tier(Tiers.CONTINENT)
				.build();
	}

	/** Plain: a landform that adds nothing to the base height. Drawn to carve a flat area out of a larger landform. */
	static FeatureType plain() {
		return FeatureType.builder(PLAIN, GeometryKind.POLYGON)
				.tags("landform_area", "plain").category("landform_area").priority(90)
				.tier(Tiers.LANDFORM)
				.build();
	}

	/** Mountain region: raises the base height towards ridges and peaks. {@code height}: the offset at the highest peaks. */
	static FeatureType mountains() {
		return FeatureType.builder(MOUNTAINS, GeometryKind.POLYGON)
				.tags("landform_area", "mountains").category("landform_area").priority(90)
				.tier(Tiers.LANDFORM)
				.param(ParamSpec.number("height", 30, 900, 260))
				.build();
	}

	/** Plateau: a raised, flat-topped area. {@code height}: how far the top lies above the plain. */
	static FeatureType plateau() {
		return FeatureType.builder(PLATEAU, GeometryKind.POLYGON)
				.tags("landform_area", "plateau").category("landform_area").priority(90)
				.tier(Tiers.LANDFORM)
				.param(ParamSpec.number("height", 10, 400, 70))
				.build();
	}

	/** Water area: a large inland sea or lake basin. {@code depth}: the depth below sea level at the middle. */
	static FeatureType waterArea() {
		return FeatureType.builder(WATER_AREA, GeometryKind.POLYGON)
				.tags("landform_area", "water").category("landform_area").priority(90)
				.tier(Tiers.LANDFORM)
				.param(ParamSpec.number("depth", 3, 120, 25))
				.build();
	}

	static FeatureType hill() {
		return FeatureType.builder(HILL, GeometryKind.POINT)
				.influenceRadius(10).influenceFromParam("radius", 1)
				.tags("landform").category("landform").priority(40)
				.tier(Tiers.DETAIL)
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
				.tier(Tiers.DETAIL)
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
				.tier(Tiers.DETAIL)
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
				.tier(Tiers.DETAIL)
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
				.tier(Tiers.NETWORK)
				.param(ParamSpec.number("width", 1, 40, 4))
				.param(ParamSpec.choice("surface", List.of("dirt_path", "gravel", "cobblestone"), "dirt_path"))
				.param(ParamSpec.number("max_grade", 0.05, 1, 0.3))
				.param(ParamSpec.number("bank_width", 1, 60, 5))
				.shaper(new RoadShaper())
				.build();
	}

	/** Simple village: a point with a radius. Its parts stand in plots that the plot generator makes (design doc, section 39). */
	static FeatureType village() {
		return FeatureType.builder(VILLAGE, GeometryKind.POINT)
				.influenceFromParam("radius", 1)
				.tags("settlement").category("settlement").priority(50)
				.tier(Tiers.SETTLEMENT)
				.param(ParamSpec.number("radius", 20, 400, 80))
				// What a village wants (design doc, section 40.1): usually a market, and a smith, who needs a place of trade.
				// The wishes name tags, so another extension can offer a market or a smith in another style.
				.want(WantSpec.of("tag:market", 1, 1).withChance(0.9))
				.want(WantSpec.of("tag:craft:smith", 1, 1).withChance(0.8))
				.build();
	}

	private static final double MARKET_RADIUS = 9;
	private static final double SMITH_RADIUS = 6;

	/** Plot of the market: as close to the middle of the village as possible, on dry and flat ground. */
	static FeatureType marketPlot() {
		return circlePlot(MARKET_PLOT, MARKET_RADIUS, 4, 40);
	}

	/** Plot of the smith: next to the middle of the village. */
	static FeatureType smithPlot() {
		return circlePlot(SMITH_PLOT, SMITH_RADIUS, 4, 30);
	}

	private static FeatureType circlePlot(Id id, double radius, double maxChange, int priority) {
		double area = Math.PI * radius * radius;
		return FeatureType.builder(id, GeometryKind.POLYGON)
				.tier(Tiers.SETTLEMENT).priority(priority)
				.binding(FeatureType.Binding.BOUND).attachesTo("tag:settlement")
				.condition(ConditionSpec.of(PlotConditions.DRY_LAND).num("radius", radius))
				.condition(ConditionSpec.of(PlotConditions.FLAT_GROUND).num("radius", radius).num("max_change", maxChange))
				.plotRules(PlotRules.builder(PlotRules.Kind.CIRCLE, area, area).gap(4).bias(PlotRules.Bias.INNER).build())
				.build();
	}

	/** Market square in the middle of a village. */
	static FeatureType market() {
		return FeatureType.builder(MARKET, GeometryKind.POINT)
				.influenceRadius(0).tags("market", "trade").category("settlement").priority(40)
				.tier(Tiers.SETTLEMENT)
				.fitsPlot(MARKET_PLOT).consumesPlot(true)
				.leveling(new Leveling(4, Blocks.COBBLESTONE))
				.build();
	}

	/** Smith: needs a place of trade (tag {@code trade}: the market, later a mine or a travelling trader) in the same village (design doc, section 7). */
	static FeatureType smith() {
		return FeatureType.builder(SMITH, GeometryKind.POINT)
				.influenceRadius(0).tags("craft:smith").category("settlement").priority(30)
				.tier(Tiers.SETTLEMENT)
				.fitsPlot(SMITH_PLOT).consumesPlot(true)
				.need(NeedSpec.anyOf("tag:trade"))
				.leveling(new Leveling(4, Blocks.GRAVEL))
				.build();
	}
}
