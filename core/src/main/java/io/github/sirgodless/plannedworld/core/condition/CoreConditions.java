package io.github.sirgodless.plannedworld.core.condition;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import java.util.List;

/**
 * The combinations of conditions that the core brings along (design doc, section 6): {@code all}, {@code any}
 * and {@code not}. They read nothing themselves and evaluate the nested conditions at the same position.
 */
public final class CoreConditions {

	public static final Id ALL = new Id("plannedworld", "all");
	public static final Id ANY = new Id("plannedworld", "any");
	public static final Id NOT = new Id("plannedworld", "not");

	private CoreConditions() {
	}

	public static List<Condition> all() {
		return List.of(new All(), new Any(), new Not());
	}

	/** All nested conditions hold. The weight is the product. Without nested conditions it holds. */
	private static final class All implements Condition {
		@Override
		public Id id() {
			return ALL;
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double weight = 1;
			for (ConditionSpec child : spec.children()) {
				ConditionResult r = ctx.evaluate(child);
				if (!r.ok()) {
					return r;
				}
				weight *= r.weight();
			}
			return ConditionResult.pass(weight);
		}
	}

	/** At least one nested condition holds. The weight is the highest. Without nested conditions it fails. */
	private static final class Any implements Condition {
		@Override
		public Id id() {
			return ANY;
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			double best = -1;
			LocalizedText first = null;
			for (ConditionSpec child : spec.children()) {
				ConditionResult r = ctx.evaluate(child);
				if (r.ok()) {
					best = Math.max(best, r.weight());
				} else if (first == null) {
					first = r.reason();
				}
			}
			if (best >= 0) {
				return ConditionResult.pass(best);
			}
			return ConditionResult.fail(first == null ? LocalizedText.of("condition.any.empty") : LocalizedText.of("condition.any.failed", argsOf(first)));
		}
	}

	/** The nested condition (exactly one) does not hold. */
	private static final class Not implements Condition {
		@Override
		public Id id() {
			return NOT;
		}

		@Override
		public ConditionResult evaluate(ConditionContext ctx, ConditionSpec spec) {
			if (spec.children().size() != 1) {
				return ConditionResult.fail(LocalizedText.of("condition.not.arity", Integer.toString(spec.children().size())));
			}
			ConditionResult r = ctx.evaluate(spec.children().get(0));
			return r.ok() ? ConditionResult.fail(LocalizedText.of("condition.not.failed", spec.children().get(0).type().toString()))
					: ConditionResult.pass();
		}
	}

	private static String[] argsOf(LocalizedText t) {
		String[] a = new String[t.args().size() + 1];
		a[0] = t.key();
		for (int i = 0; i < t.args().size(); i++) {
			a[i + 1] = t.args().get(i);
		}
		return a;
	}
}
