package io.github.sirgodless.plannedworld.api.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A wish of a feature for its contents (design doc, section 40.1): "I want at least {@code min} and at most {@code max}
 * features of this kind below me". {@code target} is a type ID, {@code tag:<tag>} or {@code category:<category>}. With
 * {@code chance} below 1 the wish only exists with that probability (so the number can be 0 although the wish names more);
 * {@code required} wishes get their space first and ignore the chance.
 *
 * <p>The type of a feature names its default wishes ({@link FeatureType#wants()}); the feature in the document can
 * change them. The two lists are merged per target ({@link #effective}): an entry of the feature replaces the entry of the
 * type with the same target, the other entries of the type stay.
 */
public record WantSpec(String target, int min, int max, double chance, boolean required) {

	/** No upper limit. */
	public static final int UNLIMITED = Integer.MAX_VALUE;

	public WantSpec {
		if (target == null || target.isBlank()) {
			throw new IllegalArgumentException("Want without a target");
		}
		if (min < 0 || max < min) {
			throw new IllegalArgumentException("Want count: 0 <= min <= max required");
		}
		if (!(chance >= 0) || chance > 1) {
			throw new IllegalArgumentException("Want chance must be between 0 and 1");
		}
	}

	public static WantSpec of(String target, int min, int max) {
		return new WantSpec(target, min, max, 1, false);
	}

	public WantSpec withChance(double c) {
		return new WantSpec(target, min, max, c, required);
	}

	public WantSpec asRequired() {
		return new WantSpec(target, min, max, 1, true);
	}

	/** Whether a type is a target of this wish: the type itself, one of its tags, or its category. */
	public boolean matches(FeatureType type) {
		if (target.startsWith("tag:")) {
			return type.tags().contains(target.substring(4));
		}
		if (target.startsWith("category:")) {
			return type.category().equals(target.substring(9));
		}
		return type.id().toString().equals(target);
	}

	/** The wishes that count: those of the feature win over those of the type with the same target. */
	public static List<WantSpec> effective(List<WantSpec> typeDefaults, List<WantSpec> ofFeature) {
		List<WantSpec> out = new ArrayList<>();
		for (WantSpec d : typeDefaults) {
			if (ofFeature.stream().noneMatch(w -> w.target().equals(d.target()))) {
				out.add(d);
			}
		}
		out.addAll(ofFeature);
		return List.copyOf(out);
	}
}
