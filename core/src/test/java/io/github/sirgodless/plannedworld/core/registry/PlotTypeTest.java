package io.github.sirgodless.plannedworld.core.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlotRules;
import io.github.sirgodless.plannedworld.core.Fixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlotTypeTest {

	private static final Id COAST = Id.parse("test:coast_plot");
	private static final Id CLIFF = Id.parse("test:cliff");

	private static FeatureType.Builder plot(FeatureType.Builder b) {
		return b.binding(FeatureType.Binding.BOUND).attachesTo("test:village")
				.plotRules(PlotRules.builder(PlotRules.Kind.BLOB, 1000, 5000).count(1, 6).cover(0, 0.5).gap(40).fill(0.8).build());
	}

	private static FeatureType coast() {
		return plot(FeatureType.builder(COAST, FeatureType.GeometryKind.POLYGON)).build();
	}

	private static ExtensionRegistry registry(FeatureType... types) {
		return ExtensionRegistry.of(List.of(Fixtures.extension("test:world", Fixtures.village()), Fixtures.extension("test:plots", types)));
	}

	@Test
	void plotTypeAndFillerAreAccepted() {
		FeatureType cliff = FeatureType.builder(CLIFF, FeatureType.GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("test:village").fitsPlot(COAST).consumesPlot(true).build();
		ExtensionRegistry reg = registry(coast(), cliff);
		assertTrue(reg.type(COAST).orElseThrow().isPlotType());
		assertEquals(PlotRules.Kind.BLOB, reg.type(COAST).orElseThrow().plotRules().shape());
		assertEquals(java.util.Set.of("test:coast_plot"), reg.type(CLIFF).orElseThrow().fitsPlot());
		assertTrue(reg.type(CLIFF).orElseThrow().consumesPlot());
	}

	@Test
	void aPlotTypeNeedsPolygonGeometryAndParents() {
		assertThrows(IllegalArgumentException.class, () -> plot(FeatureType.builder(COAST, FeatureType.GeometryKind.POINT)).build());
		FeatureType free = FeatureType.builder(COAST, FeatureType.GeometryKind.POLYGON)
				.plotRules(PlotRules.builder(PlotRules.Kind.CIRCLE, 100, 200).build()).build();
		assertThrows(RegistryException.class, () -> registry(free));
	}

	@Test
	void fitsPlotHasToNameAPlotType() {
		FeatureType cliff = FeatureType.builder(CLIFF, FeatureType.GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("test:village").fitsPlot(Fixtures.VILLAGE).build();
		assertThrows(RegistryException.class, () -> registry(cliff));
		FeatureType unknown = FeatureType.builder(CLIFF, FeatureType.GeometryKind.POINT).binding(FeatureType.Binding.BOUND)
				.attachesTo("test:village").fitsPlot(Id.parse("test:nothing")).build();
		assertThrows(RegistryException.class, () -> registry(unknown));
	}

	@Test
	void consumingWithoutAPlotIsAnError() {
		FeatureType cliff = FeatureType.builder(CLIFF, FeatureType.GeometryKind.POINT).consumesPlot(true).build();
		assertThrows(RegistryException.class, () -> registry(cliff));
	}

	@Test
	void aPlotTypeCannotFitIntoAPlot() {
		FeatureType nested = plot(FeatureType.builder(Id.parse("test:inner_plot"), FeatureType.GeometryKind.POLYGON)).fitsPlot(COAST).build();
		assertThrows(RegistryException.class, () -> registry(coast(), nested));
	}

	@Test
	void limitsAreChecked() {
		assertThrows(IllegalArgumentException.class, () -> PlotRules.builder(PlotRules.Kind.CIRCLE, 0, 10).build());
		assertThrows(IllegalArgumentException.class, () -> PlotRules.builder(PlotRules.Kind.CIRCLE, 10, 5).build());
		assertThrows(IllegalArgumentException.class, () -> PlotRules.builder(PlotRules.Kind.CIRCLE, 5, 10).count(3, 2).build());
		assertThrows(IllegalArgumentException.class, () -> PlotRules.builder(PlotRules.Kind.CIRCLE, 5, 10).cover(0.5, 1.5).build());
		assertThrows(IllegalArgumentException.class, () -> PlotRules.builder(PlotRules.Kind.CIRCLE, 5, 10).gap(-1).build());
		assertThrows(IllegalArgumentException.class, () -> PlotRules.builder(PlotRules.Kind.CIRCLE, 5, 10).fill(1.1).build());
		PlotRules defaults = PlotRules.builder(PlotRules.Kind.RECT, 5, 10).build();
		assertEquals(PlotRules.UNLIMITED, defaults.countMax());
		assertEquals(1, defaults.fill());
	}
}
