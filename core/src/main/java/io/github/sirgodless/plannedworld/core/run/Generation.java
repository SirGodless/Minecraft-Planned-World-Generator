package io.github.sirgodless.plannedworld.core.run;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.generate.GeneratorContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.core.bake.BakeException;
import io.github.sirgodless.plannedworld.core.bake.BakeOptions;
import io.github.sirgodless.plannedworld.core.bake.TiledField;
import io.github.sirgodless.plannedworld.core.condition.TerrainView;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import io.github.sirgodless.plannedworld.core.util.SplitMixRng;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Random mode (design doc, sections 11 and 18, milestone 5): turns the seed into features of the document before it is
 * baked. Works on a copy of the document and returns it; hand-placed features are never touched.
 *
 * <p>Sequence: the features that earlier runs of the generators created are removed first, so that running it again on its
 * own result gives the same document. Then the generators run by phase. Before every phase the plan is computed
 * (all stages and the resolution), so that a generator sees fields, water and conditions as they are with everything created so
 * far. The result depends only on the document, the registered generators and the seed, not on the number of threads.
 */
public final class Generation {

	private static final String SOURCE = "generation";

	/** The document with the generated features, and the messages of the generators. */
	public record Result(PlanDocument document, List<Message> messages) {
	}

	private Generation() {
	}

	public static Result run(PlanDocument input, ExtensionRegistry reg, BakeOptions opt) {
		if (!input.random()) {
			return new Result(input, List.of());
		}
		reg.requireExtensions(input);
		List<FeatureGenerator> active = new ArrayList<>();
		for (FeatureGenerator g : reg.generators()) {
			if (!allBlocked(input, g)) {
				active.add(g);
			}
		}
		Set<String> ids = new HashSet<>();
		for (FeatureGenerator g : active) {
			ids.add(g.id().toString());
		}
		PlanDocument doc = input.withFeatures(withoutGenerated(input.features(), ids));
		List<Message> messages = new ArrayList<>();
		Set<String> used = new HashSet<>();
		for (Feature f : doc.features()) {
			collectIds(f, used);
		}

		int i = 0;
		while (i < active.size()) {
			int phase = active.get(i).phase();
			int end = i;
			while (end < active.size() && active.get(end).phase() == phase) {
				end++;
			}
			if (opt.cancel().getAsBoolean()) {
				throw new BakeException(LocalizedText.of("bake.error.cancelled"));
			}
			opt.progress().report("bake.step.generate", (double) i / active.size() * 0.3);
			PlanResult result = PlanRunner.run(doc, reg, opt.threads());
			Map<Id, TiledField> fields = result.fields();
			TerrainView view = new TerrainView(doc.dimensions().seaLevel(), field(fields, StandardFields.HEIGHT),
					field(fields, StandardFields.TERRAIN_TARGET), field(fields, StandardFields.TERRAIN_WEIGHT), field(fields, StandardFields.WATER_LEVEL));
			for (int k = i; k < end; k++) {
				FeatureGenerator g = active.get(k);
				GridIndex index = GridIndex.build(doc, reg);
				Ctx ctx = new Ctx(g, doc, index, view, fields, reg, messages);
				List<Feature> created = g.generate(ctx);
				check(g, created, doc, used);
				doc = doc.withFeatures(attach(doc.features(), created));
			}
			i = end;
		}
		return new Result(doc, List.copyOf(messages));
	}

	/** The features without those that one of the generators created earlier, also below other features. */
	private static List<Feature> withoutGenerated(List<Feature> features, Set<String> generators) {
		List<Feature> kept = new ArrayList<>();
		for (Feature f : features) {
			boolean mine = f.origin().kind() == Feature.OriginKind.GENERATED && generators.contains(f.origin().generator());
			if (!mine) {
				kept.add(f.withChildren(withoutGenerated(f.children(), generators)));
			}
		}
		return kept;
	}

	/**
	 * Adds the created features: top-level, or below the feature that a {@link FeatureGenerator#PARENT_ROLE} relation names. The
	 * parent may be another created feature (a plot and what stands in it): features whose parent is not there yet wait for a
	 * later pass.
	 */
	private static List<Feature> attach(List<Feature> features, List<Feature> created) {
		List<Feature> result = new ArrayList<>(features);
		List<Feature> pending = new ArrayList<>();
		for (Feature f : created) {
			if (f.relations().stream().anyMatch(r -> r.role().equals(FeatureGenerator.PARENT_ROLE))) {
				pending.add(f);
			} else {
				result.add(f);
			}
		}
		while (!pending.isEmpty()) {
			List<Feature> waiting = new ArrayList<>();
			for (Feature f : pending) {
				String parent = f.relations().stream().filter(r -> r.role().equals(FeatureGenerator.PARENT_ROLE)).map(Feature.Relation::targetId)
						.findFirst().orElseThrow();
				boolean[] found = {false};
				Feature plain = f.withRelations(f.relations().stream().filter(r -> !r.role().equals(FeatureGenerator.PARENT_ROLE)).toList());
				List<Feature> next = addChildren(result, parent, List.of(plain), found);
				if (found[0]) {
					result = next;
				} else {
					waiting.add(f);
				}
			}
			if (waiting.size() == pending.size()) {
				throw new IllegalStateException("A generator placed features below the unknown feature "
						+ waiting.get(0).relations().stream().filter(r -> r.role().equals(FeatureGenerator.PARENT_ROLE)).findFirst().orElseThrow().targetId());
			}
			pending = waiting;
		}
		return result;
	}

	private static List<Feature> addChildren(List<Feature> features, String parentId, List<Feature> add, boolean[] found) {
		List<Feature> out = new ArrayList<>(features.size());
		for (Feature f : features) {
			if (f.id().equals(parentId)) {
				found[0] = true;
				List<Feature> children = new ArrayList<>(f.children());
				children.addAll(add);
				out.add(f.withChildren(children));
			} else {
				out.add(f.withChildren(addChildren(f.children(), parentId, add, found)));
			}
		}
		return out;
	}

	private static FieldGrid field(Map<Id, TiledField> fields, Id id) {
		return fields.get(id);
	}

	private static boolean allBlocked(PlanDocument doc, FeatureGenerator g) {
		for (Id t : g.produces()) {
			if (!isBlocked(doc, t)) {
				return false;
			}
		}
		return true;
	}

	static boolean isBlocked(PlanDocument doc, Id t) {
		return doc.blocked().contains(t.toString()) || doc.blocked().contains(t.namespace()) || doc.blocked().contains(t.namespace() + ":*");
	}

	private static void collectIds(Feature f, Set<String> out) {
		out.add(f.id());
		for (Feature c : f.children()) {
			collectIds(c, out);
		}
	}

	/** The output of a generator is part of its contract; a violation is a bug in the generator, not an error in the document. */
	private static void check(FeatureGenerator g, List<Feature> created, PlanDocument doc, Set<String> used) {
		double half = doc.worldSize() / 2.0;
		for (Feature top : created) {
			checkFeature(g, top, top, half, used);
		}
	}

	private static void checkFeature(FeatureGenerator g, Feature top, Feature f, double half, Set<String> used) {
		{
			String who = "Generator " + g.id() + ", feature " + f.id() + ": ";
			if (f.origin().kind() != Feature.OriginKind.GENERATED || !f.origin().generator().equals(g.id().toString())) {
				throw new IllegalStateException(who + "the origin must be generated by " + g.id());
			}
			if (!g.produces().contains(f.type())) {
				throw new IllegalStateException(who + "the type " + f.type() + " is not in produces()");
			}
			if (!used.add(f.id())) {
				throw new IllegalStateException(who + "the ID is already used");
			}
			if (f == top) { // children are placed relative to their parent
				io.github.sirgodless.plannedworld.api.model.Box b = f.geometry().bounds();
				if (!(b.minX() >= -half && b.maxX() < half && b.minZ() >= -half && b.maxZ() < half)) {
					throw new IllegalStateException(who + "the shape lies outside the world");
				}
			}
			for (Feature child : f.children()) {
				checkFeature(g, top, child, half, used);
			}
		}
	}

	private static final class Ctx implements GeneratorContext {
		private final FeatureGenerator generator;
		private final PlanDocument doc;
		private final GridIndex index;
		private final TerrainView terrain;
		private final Map<Id, TiledField> fields;
		private final ExtensionRegistry reg;
		private final List<Message> out;

		Ctx(FeatureGenerator generator, PlanDocument doc, GridIndex index, TerrainView terrain, Map<Id, TiledField> fields, ExtensionRegistry reg,
				List<Message> out) {
			this.generator = generator;
			this.doc = doc;
			this.index = index;
			this.terrain = terrain;
			this.fields = fields;
			this.reg = reg;
			this.out = out;
		}

		@Override
		public long seed() {
			return doc.seed();
		}

		@Override
		public long worldSize() {
			return doc.worldSize();
		}

		@Override
		public PlanDocument document() {
			return doc;
		}

		@Override
		public FeatureIndex features() {
			return index;
		}

		@Override
		public Rng random(String key) {
			return SplitMixRng.forStage(doc.seed(), "generator:" + generator.id() + ":" + key);
		}

		@Override
		public Optional<FeatureType> featureType(Id id) {
			return reg.type(id);
		}

		@Override
		public List<FeatureType> featureTypes() {
			return reg.types();
		}

		@Override
		public boolean blocked(Id type) {
			return isBlocked(doc, type);
		}

		@Override
		public MessageSink messages() {
			return out::add;
		}

		@Override
		public String generatorId() {
			return generator.id().toString();
		}

		@Override
		public ConditionResult evaluate(Feature candidate) {
			FeatureType type = reg.type(candidate.type()).orElseThrow(() -> new IllegalStateException("Unknown type " + candidate.type()));
			return evaluate(candidate, type.conditionsOf(candidate));
		}

		@Override
		public ConditionResult evaluate(Feature candidate, List<ConditionSpec> specs) {
			FeatureType type = reg.type(candidate.type()).orElseThrow(() -> new IllegalStateException("Unknown type " + candidate.type()));
			double w = 1;
			for (ConditionSpec spec : specs) {
				ConditionResult r = eval(spec, candidate, type);
				if (!r.ok()) {
					return r;
				}
				w *= r.weight();
			}
			return ConditionResult.pass(w);
		}

		private ConditionResult eval(ConditionSpec spec, Feature candidate, FeatureType type) {
			Condition c = reg.condition(spec.type()).orElseThrow(() -> new IllegalStateException("Unknown condition " + spec.type()));
			return c.evaluate(new CondCtx(c, candidate, type), spec);
		}

		@Override
		public double groundHeight(double x, double z) {
			return terrain.ground(x, z);
		}

		@Override
		public boolean underwater(double x, double z) {
			return terrain.underwater(x, z);
		}

		private final class CondCtx implements ConditionContext {
			private final Condition condition;
			private final Feature candidate;
			private final FeatureType type;

			CondCtx(Condition condition, Feature candidate, FeatureType type) {
				this.condition = condition;
				this.candidate = candidate;
				this.type = type;
			}

			@Override
			public PlacedFeature subject() {
				Geometry g = candidate.geometry();
				return new PlacedFeature(candidate, g, g.bounds(), null);
			}

			@Override
			public FeatureType subjectType() {
				return type;
			}

			@Override
			public double x() {
				return candidate.geometry().anchorX();
			}

			@Override
			public double z() {
				return candidate.geometry().anchorZ();
			}

			@Override
			public long seed() {
				return doc.seed();
			}

			@Override
			public PlanDocument document() {
				return doc;
			}

			@Override
			public FeatureIndex features() {
				return index;
			}

			@Override
			public FieldGrid field(Id id) {
				if (!condition.readsFields().contains(id)) {
					throw new IllegalStateException("Condition " + condition.id() + " accesses the undeclared field " + id);
				}
				return fields.get(id);
			}

			@Override
			public double groundHeight(double px, double pz) {
				return terrain.ground(px, pz);
			}

			@Override
			public boolean underwater(double px, double pz) {
				return terrain.underwater(px, pz);
			}

			@Override
			public Optional<FeatureType> featureType(Id id) {
				return reg.type(id);
			}

			@Override
			public ConditionResult evaluate(ConditionSpec spec) {
				return eval(spec, candidate, type);
			}
		}
	}
}
