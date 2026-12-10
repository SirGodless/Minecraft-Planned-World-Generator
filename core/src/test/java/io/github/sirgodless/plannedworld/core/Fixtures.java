package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Registry;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Shared test data: a small extension with village, smith and river. */
public final class Fixtures {

	public static final Id VILLAGE = Id.parse("test:village");
	public static final Id SMITH = Id.parse("test:smith");
	public static final Id RIVER = Id.parse("test:river");

	private Fixtures() {
	}

	public static FeatureType village() {
		return FeatureType.builder(VILLAGE, FeatureType.GeometryKind.POINT).influenceRadius(200).tags("settlement")
				.param(FeatureType.ParamSpec.integer("population", 1, 1000, 50))
				.param(FeatureType.ParamSpec.number("size", 10, 500, 100))
				.param(FeatureType.ParamSpec.choice("style", List.of("plain", "stone"), "plain"))
				.category("settlement").build();
	}

	public static FeatureType smith() {
		return FeatureType.builder(SMITH, FeatureType.GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("tag:settlement").maxPerParent(1).priority(5).category("craft").build();
	}

	public static FeatureType river() {
		return FeatureType.builder(RIVER, FeatureType.GeometryKind.POLYLINE).influenceRadius(50)
				.param(FeatureType.ParamSpec.number("depth", 0.5, 20, 2)).tags("water").build();
	}

	public static Extension extension(String id, FeatureType... types) {
		return new Extension() {
			@Override
			public Id id() {
				return Id.parse(id);
			}

			@Override
			public String version() {
				return "1.0";
			}

			@Override
			public void register(Registry r) {
				for (FeatureType t : types) {
					r.featureType(t);
				}
			}
		};
	}

	public static Extension extension(String id, Consumer<Registry> body) {
		return new Extension() {
			@Override
			public Id id() {
				return Id.parse(id);
			}

			@Override
			public String version() {
				return "1.0";
			}

			@Override
			public void register(Registry r) {
				body.accept(r);
			}
		};
	}

	public static ExtensionRegistry testRegistry() {
		return ExtensionRegistry.of(List.of(extension("test:world", village(), smith(), river())));
	}

	public static Feature villageAt(String id, double x, double z, int population) {
		return Feature.create(id, VILLAGE, new Geometry.PointGeom(x, z)).withParam("population", new ParamValue.Int(population));
	}

	public static Feature smithAt(String id, double dx, double dz) {
		return Feature.create(id, SMITH, new Geometry.PointGeom(dx, dz))
				.withOrigin(Feature.Origin.generated("test:random")).withMustHave(true);
	}

	public static Feature riverFeature(String id) {
		return Feature.create(id, RIVER, new Geometry.Polyline(List.of(
				new Geometry.Vertex(-1000, -500, Map.of("width", 4.0)),
				new Geometry.Vertex(0, 0, Map.of("width", 6.0)),
				new Geometry.Vertex(2500, 800, Map.of("width", 9.0)))))
				.withParam("depth", new ParamValue.Num(3.5));
	}

	/** Document with two villages (one with a smith), a river and a reference. */
	public static PlanDocument sampleDocument() {
		Feature v1 = villageAt("village-1", 1000, 1000, 120).withChildren(List.of(smithAt("smith-1", 30, -20)))
				.withTags(List.of("big")).withParam("style", new ParamValue.Choice("stone"));
		Feature v2 = villageAt("village-2", -3000, 500, 40);
		Feature river = riverFeature("river-1").withRelations(List.of(new Feature.Relation("mouth", "village-2")));
		return PlanDocument.empty(16384, 12345L)
				.withExtensions(List.of(new PlanDocument.ExtensionRef(Id.parse("test:world"), "1.0")))
				.withBlocked(List.of("other:*"))
				.withFeatures(List.of(river, v2, v1));
	}
}
