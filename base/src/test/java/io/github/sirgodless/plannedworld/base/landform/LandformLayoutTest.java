package io.github.sirgodless.plannedworld.base.landform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.base.BaseFeatures;
import io.github.sirgodless.plannedworld.base.continent.ContinentLayoutTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Tests of the regions that the landform generator cuts out of a continent (milestone 9b). */
class LandformLayoutTest {

	/** A continent of 6000 x 5000 blocks with a notch, centred off the origin. */
	static PlacedFeature continent() {
		double[][] v = {{-3000, -2500}, {3000, -2500}, {3000, 2500}, {500, 2500}, {500, 800}, {-500, 800}, {-500, 2500}, {-3000, 2500}};
		List<Geometry.PointGeom> points = new ArrayList<>();
		for (double[] p : v) {
			points.add(new Geometry.PointGeom(p[0], p[1]));
		}
		Geometry.Polygon poly = new Geometry.Polygon(points);
		Feature f = Feature.create("continent_01", BaseFeatures.CONTINENT, poly);
		return new PlacedFeature(f, poly, new Box(-3000, -2500, 3000, 2500), null);
	}

	@Test
	void theRegionsAreValidRingsInsideTheContinent() {
		PlacedFeature c = continent();
		List<LandformGenerator.Region> regions = LandformGenerator.regions(c, ContinentLayoutTest.rng(7));
		assertFalse(regions.isEmpty());
		for (LandformGenerator.Region r : regions) {
			List<Geometry.PointGeom> points = new ArrayList<>();
			for (int k = 0; k < r.ring().size(); k++) {
				points.add(new Geometry.PointGeom(r.ring().x()[k], r.ring().z()[k]));
			}
			Geometry.Polygon poly = new Geometry.Polygon(points);
			assertFalse(GeometryMath.selfIntersects(poly));
			assertTrue(r.ring().area() >= 400.0 * 400.0);
			assertTrue(Set.of(StandardFields.LANDFORM_MOUNTAINS, StandardFields.LANDFORM_PLATEAU, StandardFields.LANDFORM_WATER)
					.contains(r.landform()));
			// The centre of mass of the ring is on the continent (the regions are cut out of it, with one cell of play)
			double cx = 0;
			double cz = 0;
			for (int k = 0; k < points.size(); k++) {
				cx += points.get(k).x() / points.size();
				cz += points.get(k).z() / points.size();
			}
			assertTrue(cx > -3200 && cx < 3200 && cz > -2700 && cz < 2700);
		}
	}

	@Test
	void theSameSeedGivesTheSameRegions() {
		List<LandformGenerator.Region> a = LandformGenerator.regions(continent(), ContinentLayoutTest.rng(11));
		List<LandformGenerator.Region> b = LandformGenerator.regions(continent(), ContinentLayoutTest.rng(11));
		assertEquals(a.size(), b.size());
		for (int i = 0; i < a.size(); i++) {
			assertEquals(a.get(i).landform(), b.get(i).landform());
			assertEquals(a.get(i).draw(), b.get(i).draw());
			assertTrue(java.util.Arrays.equals(a.get(i).ring().x(), b.get(i).ring().x()));
			assertTrue(java.util.Arrays.equals(a.get(i).ring().z(), b.get(i).ring().z()));
		}
	}

	@Test
	void differentSeedsGiveDifferentRegions() {
		List<LandformGenerator.Region> a = LandformGenerator.regions(continent(), ContinentLayoutTest.rng(1));
		List<LandformGenerator.Region> b = LandformGenerator.regions(continent(), ContinentLayoutTest.rng(2));
		assertFalse(a.size() == b.size() && a.get(0).ring().area() == b.get(0).ring().area());
	}
}
