package io.github.sirgodless.plannedworld.base.shape;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.field.ClaimResponse;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.ClaimSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.base.BaseExtension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shapes the terrain according to the features (design doc, sections 10 and 22). Features are processed from high to
 * low priority, ties by ID. Each feature type brings its own
 * {@code TerrainShaper}. Claims are checked beforehand. If a shaper fails, the feature is
 * skipped and reported.
 */
public final class ShapeStage implements Stage {

	public static final Id ID = new Id("plannedworld", "shape");

	@Override
	public Id id() {
		return ID;
	}

	@Override
	public Set<Id> readsFields() {
		return Set.of(StandardFields.HEIGHT);
	}

	@Override
	public Set<Id> writesFields() {
		return Set.of(StandardFields.TERRAIN_TARGET, StandardFields.TERRAIN_WEIGHT, StandardFields.TERRAIN_PROTECT,
				StandardFields.WATER_LEVEL, StandardFields.SURFACE);
	}

	private record Entry(PlacedFeature placed, FeatureType type) {
	}

	@Override
	public void run(StageContext ctx) {
		String source = BaseExtension.ID.toString();
		List<Entry> entries = new ArrayList<>();
		for (PlacedFeature pf : ctx.features().all()) {
			ctx.featureType(pf.feature().type()).ifPresent(t -> {
				if (t.shaper() != null && !blocked(ctx, t)) {
					entries.add(new Entry(pf, t));
				}
			});
		}
		entries.sort(Comparator.<Entry>comparingInt(e -> -e.type().priority()).thenComparing(e -> e.placed().feature().id()));

		Set<String> skipped = checkClaims(ctx, entries, source);

		ShapeContextImpl shape = new ShapeContextImpl(ctx);
		for (Entry e : entries) {
			Feature f = e.placed().feature();
			if (skipped.contains(f.id())) {
				continue;
			}
			shape.begin(f.id());
			try {
				e.type().shaper().shape(shape, e.placed());
				shape.commit();
			} catch (RuntimeException ex) {
				shape.discard();
				ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, f.id(), e.type().id().namespace(),
						LocalizedText.of("shape.failed", e.type().id().toString(), f.id(), String.valueOf(ex.getMessage()))));
			}
		}
	}

	private static boolean blocked(StageContext ctx, FeatureType t) {
		return ctx.document().blocked().contains(t.id().toString()) || ctx.document().blocked().contains(t.id().namespace());
	}

	/** Checks claims. Returns the IDs of the features that are not built because of {@code SKIP}. */
	private static Set<String> checkClaims(StageContext ctx, List<Entry> entries, String source) {
		Set<String> skipped = new HashSet<>();
		Set<String> reported = new HashSet<>();
		for (Entry claimer : entries) {
			for (ClaimSpec spec : claimer.type().claims()) {
				double limit = spec.distance() + (spec.distanceParam() == null ? 0
						: spec.distanceFactor() * claimer.type().numberParam(claimer.placed().feature(), spec.distanceParam()));
				Box area = claimer.placed().bounds().expand(limit);
				for (PlacedFeature other : ctx.features().query(area)) {
					if (other.feature().id().equals(claimer.placed().feature().id())) {
						continue;
					}
					FeatureType otherType = ctx.featureType(other.feature().type()).orElse(null);
					if (otherType == null || !otherType.tags().contains(spec.repelsTag())) {
						continue;
					}
					double d = GeometryMath.distance(claimer.placed().geometry(), other.geometry());
					if (d >= limit) {
						continue;
					}
					String pair = other.feature().id() + "|" + claimer.placed().feature().id();
					if (!reported.add(pair)) {
						continue;
					}
					ClaimResponse response = otherType.responseTo(spec.repelsTag());
					boolean generated = other.feature().origin().kind() == Feature.OriginKind.GENERATED;
					if (response == ClaimResponse.SKIP && generated) {
						skipped.add(other.feature().id());
						ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, other.feature().id(), source,
								LocalizedText.of("claim.skipped", other.feature().id(), claimer.placed().feature().id(), spec.repelsTag(),
										Long.toString(Math.round(d)))));
					} else {
						ctx.messages().add(new Message(Message.Severity.WARNING, other.feature().id(), source,
								LocalizedText.of("claim.violation", other.feature().id(), claimer.placed().feature().id(), spec.repelsTag(),
										Long.toString(Math.round(d)), Long.toString(Math.round(limit)))));
					}
				}
			}
		}
		return skipped;
	}
}
