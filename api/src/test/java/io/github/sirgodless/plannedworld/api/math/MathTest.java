package io.github.sirgodless.plannedworld.api.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The shared math helpers: values calculated independently in Python (same IEEE double operations). */
class MathTest {

	@Test
	void mixMatchesTheReferenceValue() {
		assertEquals(6238072747940578789L, Mix.mix(1));
		assertEquals(0L, Mix.mix(0));
	}

	@Test
	void valueNoiseMatchesTheReferenceValues() {
		assertEquals(0.4454899805130206, ValueNoise.value(12345, 3, 10.25, -7.75), 0);
		assertEquals(0.7323061292536222, ValueNoise.fbm(12345, 3, 10.25, -7.75, 4), 0);
	}

	@Test
	void valueNoiseStaysInTheUnitRange() {
		for (int i = 0; i < 2000; i++) {
			double v = ValueNoise.fbm(7, 1, i * 0.37 - 300, i * -0.91 + 50, 3);
			assertTrue(v >= 0 && v < 1, "value " + v);
		}
	}

	@Test
	void smoothstepIsClampedAndMonotonic() {
		assertEquals(0, Smooth.step(-5), 0);
		assertEquals(1, Smooth.step(5), 0);
		assertEquals(0.5, Smooth.step(0.5), 0);
		double last = 0;
		for (int i = 0; i <= 100; i++) {
			double v = Smooth.step(i / 100.0);
			assertTrue(v >= last);
			last = v;
		}
		assertEquals(Smooth.curve(0.3), Smooth.step(0.3), 0);
	}
}
