package io.github.sirgodless.plannedworld.api.generate;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.model.Feature;
import java.util.List;
import java.util.Set;

/**
 * Random mode (design doc, sections 6 and 11): turns the seed into features of the document. A generator only reads
 * (through {@link GeneratorContext}) and returns new features with the origin {@code generated} and its own ID. The core
 * adds them to the document, which is baked like any other.
 *
 * <p>Generators run in phases: all generators of a lower phase finish before the plan is computed again, so a generator of
 * a later phase can read what the earlier ones shaped (for example villages look for the lakes). Inside a phase the
 * generators run in the order of their IDs and see the features of the ones before.
 */
public interface FeatureGenerator {

	Id id();

	/** Lower phases run first. */
	int phase();

	/** Feature types that this generator creates. It does not run if all of them are blocked in the document. */
	Set<Id> produces();

	/** New features. They must have the origin {@code generated} with {@link #id()}, unique IDs and positions inside the world. */
	List<Feature> generate(GeneratorContext context);
}
