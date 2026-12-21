package io.github.sirgodless.plannedworld.core.registry;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Registry;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.generate.FeatureGenerator;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.ParamValue;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StandardStages;
import io.github.sirgodless.plannedworld.core.condition.ConditionChecks;
import io.github.sirgodless.plannedworld.core.condition.CoreConditions;
import io.github.sirgodless.plannedworld.core.document.Validation;
import io.github.sirgodless.plannedworld.core.resolve.ResolveStage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * All registrations, sorted by ID and therefore independent of the load order of the extensions
 * (design doc, section 5). Checks consistency and provides the stages in a fixed order.
 */
public final class ExtensionRegistry {

	private final List<PlanDocument.ExtensionRef> refs;
	private final TreeMap<Id, FeatureType> types = new TreeMap<>();
	private final TreeMap<Id, String> typeSource = new TreeMap<>();
	private final TreeMap<Id, FieldDef> fields = new TreeMap<>();
	private final TreeMap<Id, String> fieldSource = new TreeMap<>();
	private final TreeMap<Id, Condition> conditions = new TreeMap<>();
	private final TreeMap<Id, String> conditionSource = new TreeMap<>();
	private final TreeMap<Id, FeatureGenerator> generators = new TreeMap<>();
	private final TreeMap<Id, String> generatorSource = new TreeMap<>();
	private final TreeMap<Id, Stage> stages = new TreeMap<>();
	private final TreeMap<Id, String> stageSource = new TreeMap<>();
	private List<Stage> order = List.of();

	private ExtensionRegistry(List<PlanDocument.ExtensionRef> refs) {
		this.refs = refs;
	}

	public static ExtensionRegistry of(Collection<? extends Extension> extensions) {
		List<Extension> sorted = new ArrayList<>(extensions);
		sorted.sort(Comparator.comparing(Extension::id));
		List<PlanDocument.ExtensionRef> refs = new ArrayList<>();
		Set<Id> seen = new HashSet<>();
		for (Extension e : sorted) {
			if (!seen.add(e.id())) {
				throw new RegistryException(e.id().toString(), "Extension is loaded twice");
			}
			refs.add(new PlanDocument.ExtensionRef(e.id(), e.version()));
		}
		ExtensionRegistry reg = new ExtensionRegistry(List.copyOf(refs));
		for (Condition c : CoreConditions.all()) {
			reg.addCondition("core", c);
		}
		for (Extension e : sorted) {
			String source = e.id().toString();
			e.register(new Registry() {
				@Override
				public void featureType(FeatureType type) {
					reg.addType(source, type);
				}

				@Override
				public void field(FieldDef field) {
					reg.addField(source, field);
				}

				@Override
				public void stage(Stage stage) {
					reg.addStage(source, stage);
				}

				@Override
				public void condition(Condition condition) {
					reg.addCondition(source, condition);
				}

				@Override
				public void generator(FeatureGenerator generator) {
					reg.addGenerator(source, generator);
				}
			});
		}
		reg.addResolveStage();
		for (FeatureGenerator g : io.github.sirgodless.plannedworld.core.plots.PlotGenerator.forTypes(reg.types())) {
			reg.addGenerator("core", g);
		}
		for (FeatureGenerator g : io.github.sirgodless.plannedworld.core.plots.PlotFiller.forTypes(reg.types())) {
			reg.addGenerator("core", g);
		}
		reg.checkConsistency();
		reg.order = reg.computeOrder();
		return reg;
	}

	// ---- queries ----

	public List<PlanDocument.ExtensionRef> extensions() {
		return refs;
	}

	public Optional<FeatureType> type(Id id) {
		return Optional.ofNullable(types.get(id));
	}

	public List<FeatureType> types() {
		return List.copyOf(types.values());
	}

	public Optional<Condition> condition(Id id) {
		return Optional.ofNullable(conditions.get(id));
	}

	public List<Condition> conditions() {
		return List.copyOf(conditions.values());
	}

	/** Generators of the random mode in the order in which they run: by phase, then by ID. */
	public List<FeatureGenerator> generators() {
		List<FeatureGenerator> list = new ArrayList<>(generators.values());
		list.sort(Comparator.comparingInt(FeatureGenerator::phase).thenComparing(FeatureGenerator::id));
		return List.copyOf(list);
	}

	public Optional<FieldDef> field(Id id) {
		return Optional.ofNullable(fields.get(id));
	}

	public List<FieldDef> fields() {
		return List.copyOf(fields.values());
	}

	/** Extension that a type comes from. */
	public String sourceOfType(Id id) {
		return typeSource.getOrDefault(id, "?");
	}

	/** Stages in the order in which they run. */
	public List<Stage> stagesInOrder() {
		return order;
	}

	/** Types that may attach to a parent of this type, sorted by ID. */
	public List<FeatureType> partsOf(Id parent) {
		FeatureType p = types.get(parent);
		List<FeatureType> result = new ArrayList<>();
		if (p == null) {
			return result;
		}
		for (FeatureType t : types.values()) {
			if (p.accepts(t)) {
				result.add(t);
			}
		}
		return result;
	}

	/** Aborts if the document names an extension that is not loaded. */
	public void requireExtensions(PlanDocument doc) {
		Map<Id, String> loaded = new HashMap<>();
		for (PlanDocument.ExtensionRef r : refs) {
			loaded.put(r.id(), r.version());
		}
		for (PlanDocument.ExtensionRef need : doc.extensions()) {
			if (!loaded.containsKey(need.id())) {
				throw new MissingExtensionException(need.id().toString(), need.version());
			}
		}
	}

	// ---- construction ----

	private void addType(String source, FeatureType t) {
		if (types.containsKey(t.id())) {
			throw new RegistryException(source, "Feature type " + t.id() + " is already registered by " + typeSource.get(t.id()));
		}
		Set<String> names = new HashSet<>();
		for (FeatureType.ParamSpec p : t.params()) {
			if (!names.add(p.name())) {
				throw new RegistryException(source, "Type " + t.id() + ": duplicate parameter " + p.name());
			}
			checkSpec(source, "Type " + t.id(), p);
		}
		if (t.binding() == FeatureType.Binding.BOUND && t.attachesTo().isEmpty()) {
			throw new RegistryException(source, "Type " + t.id() + " is 'bound' but names no parent (attachesTo)");
		}
		types.put(t.id(), t);
		typeSource.put(t.id(), source);
	}

	private void checkSpec(String source, String owner, FeatureType.ParamSpec p) {
		String where = owner + ", parameter " + p.name() + ": ";
		if (p.min() != null && p.max() != null && p.min() > p.max()) {
			throw new RegistryException(source, where + "minimum is greater than maximum");
		}
		if (p.defaultValue() == null) {
			throw new RegistryException(source, where + "default value missing");
		}
		if (!Validation.kindMatches(p.kind(), p.defaultValue())) {
			throw new RegistryException(source, where + "default value has the wrong kind");
		}
		Double v = Validation.numeric(p.defaultValue());
		if (v != null && ((p.min() != null && v < p.min()) || (p.max() != null && v > p.max()))) {
			throw new RegistryException(source, where + "default value is outside the bounds");
		}
		if (p.kind() == FeatureType.ParamKind.CHOICE) {
			if (p.choices().isEmpty() || !(p.defaultValue() instanceof ParamValue.Choice c) || !p.choices().contains(c.value())) {
				throw new RegistryException(source, where + "choice is empty or default value is not in the choice");
			}
		}
	}

	private void addCondition(String source, Condition c) {
		if (conditions.containsKey(c.id())) {
			throw new RegistryException(source, "Condition " + c.id() + " is already registered by " + conditionSource.get(c.id()));
		}
		Set<String> names = new HashSet<>();
		for (FeatureType.ParamSpec p : c.params()) {
			if (!names.add(p.name())) {
				throw new RegistryException(source, "Condition " + c.id() + ": duplicate parameter " + p.name());
			}
			checkSpec(source, "Condition " + c.id(), p);
		}
		conditions.put(c.id(), c);
		conditionSource.put(c.id(), source);
	}

	private void addGenerator(String source, FeatureGenerator g) {
		if (generators.containsKey(g.id())) {
			throw new RegistryException(source, "Generator " + g.id() + " is already registered by " + generatorSource.get(g.id()));
		}
		if (g.phase() < 0) {
			throw new RegistryException(source, "Generator " + g.id() + ": the phase must not be negative");
		}
		if (g.produces().isEmpty()) {
			throw new RegistryException(source, "Generator " + g.id() + " names no feature type that it produces");
		}
		generators.put(g.id(), g);
		generatorSource.put(g.id(), source);
	}

	private void addField(String source, FieldDef f) {
		if (fields.containsKey(f.id())) {
			throw new RegistryException(source, "Field " + f.id() + " is already registered by " + fieldSource.get(f.id()));
		}
		fields.put(f.id(), f);
		fieldSource.put(f.id(), source);
	}

	private void addStage(String source, Stage s) {
		if (stages.containsKey(s.id())) {
			throw new RegistryException(source, "Stage " + s.id() + " is already registered by " + stageSource.get(s.id()));
		}
		stages.put(s.id(), s);
		stageSource.put(s.id(), source);
	}

	private void checkConsistency() {
		for (FeatureGenerator g : generators.values()) {
			for (Id produced : g.produces()) {
				if (!types.containsKey(produced)) {
					throw new RegistryException(generatorSource.get(g.id()), "Generator " + g.id() + " produces the unknown type " + produced);
				}
			}
		}
		for (FeatureType t : types.values()) {
			for (String a : t.attachesTo()) {
				if (!a.startsWith("tag:") && !types.containsKey(Id.parse(a))) {
					throw new RegistryException(typeSource.get(t.id()), "Type " + t.id() + ": attachesTo names unknown type " + a);
				}
			}
		}
		for (Condition c : conditions.values()) {
			for (Id f : c.readsFields()) {
				if (!fields.containsKey(f)) {
					throw new RegistryException(conditionSource.get(c.id()), "Condition " + c.id() + " names unknown field " + f);
				}
			}
		}
		for (FeatureType t : types.values()) {
			checkConditionsAndNeeds(t);
		}
		checkNeedCycles();
		checkTiers();
		checkPlotTypes();
		for (Stage s : stages.values()) {
			String source = stageSource.get(s.id());
			for (Id f : union(union(s.readsFields(), s.writesFields()), s.observesFields())) {
				if (!fields.containsKey(f)) {
					throw new RegistryException(source, "Stage " + s.id() + " names unknown field " + f);
				}
			}
			for (Id a : s.runsAfter()) {
				if (!stages.containsKey(a)) {
					throw new RegistryException(source, "Stage " + s.id() + " is to run after unknown stage " + a);
				}
			}
		}
	}

	private void checkConditionsAndNeeds(FeatureType t) {
		String source = typeSource.get(t.id());
		for (ConditionSpec c : t.conditions()) {
			for (io.github.sirgodless.plannedworld.api.LocalizedText problem : ConditionChecks.check(c, this, t.id().toString())) {
				throw new RegistryException(source, "Type " + t.id() + ", default condition: " + problem.key() + " " + problem.args());
			}
		}
		for (NeedSpec n : t.needs()) {
			for (String a : n.anyOf()) {
				// A tag may have no type (yet); a type ID has to exist
				if (!a.startsWith("tag:") && !types.containsKey(Id.parse(a))) {
					throw new RegistryException(source, "Type " + t.id() + ": needs unknown type " + a);
				}
			}
		}
	}

	/**
	 * Dependencies only point from the finer to the coarser level (terrain redesign, section 10): a type needs types of the same
	 * or a coarser level (a tier number that is not greater), and a part is not coarser than its parent. A parent never depends
	 * on its subtree. Types without a tier are exempt.
	 */
	private void checkTiers() {
		for (FeatureType t : types.values()) {
			if (t.tier() == 0) {
				continue;
			}
			for (NeedSpec n : t.needs()) {
				for (FeatureType needed : types.values()) {
					if (n.matches(needed) && needed.tier() != 0 && needed.tier() > t.tier()) {
						throw new RegistryException(typeSource.get(t.id()), "Type " + t.id() + " (tier " + t.tier() + ") needs " + needed.id()
								+ " of tier " + needed.tier() + ": a type may only need the same or a coarser level");
					}
				}
			}
			for (FeatureType parent : types.values()) {
				if (parent.tier() != 0 && parent.tier() > t.tier() && parent.accepts(t)) {
					throw new RegistryException(typeSource.get(t.id()), "Type " + t.id() + " (tier " + t.tier() + ") attaches to "
							+ parent.id() + " of tier " + parent.tier() + ": a part must not be above its parent");
				}
			}
		}
	}

	/** Plot types (design doc, section 39): they are bound to parents, and the types that fit into a plot name plot types. */
	private void checkPlotTypes() {
		for (FeatureType t : types.values()) {
			String source = typeSource.get(t.id());
			if (t.isPlotType()) {
				if (t.binding() != FeatureType.Binding.BOUND || t.attachesTo().isEmpty()) {
					throw new RegistryException(source, "Plot type " + t.id() + " has to be bound (attachesTo) to the types that offer it");
				}
				if (!t.fitsPlot().isEmpty()) {
					throw new RegistryException(source, "Plot type " + t.id() + " cannot itself fit into a plot");
				}
			}
			for (String plotType : t.fitsPlot()) {
				FeatureType plot = types.get(Id.parse(plotType));
				if (plot == null || !plot.isPlotType()) {
					throw new RegistryException(source, "Type " + t.id() + ": fitsPlot names " + plotType + ", which is not a plot type");
				}
			}
			if (t.consumesPlot() && t.fitsPlot().isEmpty()) {
				throw new RegistryException(source, "Type " + t.id() + " consumes a plot but fits into none");
			}
		}
	}

	/** Dependencies must not form a cycle (design doc, section 7). */
	private void checkNeedCycles() {
		Set<Id> done = new HashSet<>();
		for (FeatureType t : types.values()) {
			walkNeeds(t.id(), new ArrayList<>(), done);
		}
	}

	private void walkNeeds(Id id, List<Id> path, Set<Id> done) {
		if (done.contains(id)) {
			return;
		}
		if (path.contains(id)) {
			List<String> cycle = new ArrayList<>();
			for (Id p : path.subList(path.indexOf(id), path.size())) {
				cycle.add(p.toString());
			}
			cycle.add(id.toString());
			throw new RegistryException(typeSource.get(id), "Cycle between dependencies: " + String.join(" -> ", cycle));
		}
		path.add(id);
		for (NeedSpec n : types.get(id).needs()) {
			for (FeatureType needed : types.values()) {
				if (n.matches(needed) && !needed.id().equals(id)) {
					walkNeeds(needed.id(), path, done);
				}
			}
		}
		path.remove(path.size() - 1);
		done.add(id);
	}

	/** Adds the resolution stage of the core. It reads the terrain and everything that conditions and plot providers read. */
	private void addResolveStage() {
		if (stages.containsKey(StandardStages.RESOLVE)) {
			throw new RegistryException(stageSource.get(StandardStages.RESOLVE), "The stage " + StandardStages.RESOLVE + " belongs to the core");
		}
		Set<Id> reads = new TreeSet<>();
		for (Id f : List.of(StandardFields.HEIGHT, StandardFields.TERRAIN_TARGET, StandardFields.TERRAIN_WEIGHT, StandardFields.WATER_LEVEL)) {
			if (fields.containsKey(f)) {
				reads.add(f);
			}
		}
		for (Condition c : conditions.values()) {
			reads.addAll(c.readsFields());
		}
		for (Id f : reads) {
			if (!fields.containsKey(f)) {
				throw new RegistryException("core", "A plot provider names unknown field " + f);
			}
		}
		addStage("core", new ResolveStage(this, reads));
	}

	/** Whether {@code first} has to run before {@code second} (transitively) according to the edges. */
	private static boolean precedes(Map<Id, Set<Id>> after, Id first, Id second) {
		Set<Id> seen = new HashSet<>();
		java.util.ArrayDeque<Id> todo = new java.util.ArrayDeque<>();
		todo.add(second);
		while (!todo.isEmpty()) {
			Id x = todo.poll();
			for (Id p : after.get(x)) {
				if (p.equals(first)) {
					return true;
				}
				if (seen.add(p)) {
					todo.add(p);
				}
			}
		}
		return false;
	}

	private static Set<Id> union(Set<Id> a, Set<Id> b) {
		Set<Id> r = new TreeSet<>(a);
		r.addAll(b);
		return r;
	}

	/**
	 * Order of the stages. Hard: B after A if B names A in {@code runsAfter}. Soft: B after A if A writes a field that
	 * B reads (a soft edge that contradicts a hard one is dropped: the stage then sees the state before the later
	 * one), and with two writers the stage ID decides unless the order is already fixed. Ties are broken by ID.
	 */
	private List<Stage> computeOrder() {
		List<Id> ids = new ArrayList<>(stages.keySet());
		Map<Id, Set<Id>> after = new HashMap<>();
		for (Id id : ids) {
			after.put(id, new TreeSet<>());
		}
		for (Id b : ids) {
			for (Id a : stages.get(b).runsAfter()) {
				after.get(b).add(a);
			}
		}
		Map<Id, Set<Id>> hard = new HashMap<>();
		for (Id id : ids) {
			hard.put(id, new TreeSet<>(after.get(id)));
		}
		for (Id a : ids) {
			for (Id b : ids) {
				if (a.equals(b)) {
					continue;
				}
				Stage sa = stages.get(a);
				Stage sb = stages.get(b);
				boolean edge = false;
				for (Id f : sa.writesFields()) {
					if (sb.readsFields().contains(f)) {
						edge = true;
					}
				}
				if (edge && !precedes(hard, b, a)) {
					after.get(b).add(a);
				}
			}
		}
		for (Id a : ids) {
			for (Id b : ids) {
				if (a.compareTo(b) >= 0) {
					continue;
				}
				Stage sa = stages.get(a);
				Stage sb = stages.get(b);
				boolean edge = false;
				for (Id f : sa.writesFields()) {
					if (sb.writesFields().contains(f)) {
						edge = true;
					}
				}
				if (edge && !precedes(after, b, a)) {
					after.get(b).add(a);
				}
			}
		}
		Map<Id, Integer> open = new HashMap<>();
		for (Id id : ids) {
			open.put(id, after.get(id).size());
		}
		PriorityQueue<Id> ready = new PriorityQueue<>();
		for (Id id : ids) {
			if (open.get(id) == 0) {
				ready.add(id);
			}
		}
		List<Stage> result = new ArrayList<>();
		while (!ready.isEmpty()) {
			Id next = ready.poll();
			result.add(stages.get(next));
			for (Id id : ids) {
				if (after.get(id).remove(next)) {
					int left = open.merge(id, -1, Integer::sum);
					if (left == 0) {
						ready.add(id);
					}
				}
			}
		}
		if (result.size() != ids.size()) {
			List<String> cyc = new ArrayList<>();
			for (Id id : ids) {
				if (open.get(id) > 0) {
					cyc.add(id.toString());
				}
			}
			throw new RegistryException(stageSource.get(stages.get(ids.stream().filter(i -> open.get(i) > 0).findFirst().get()).id()),
					"Cycle between stages: " + String.join(", ", cyc));
		}
		return List.copyOf(result);
	}
}
