package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.Extension;
import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.ParamValue;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.Registry;
import io.github.sirgodless.plannedworld.api.Stage;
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
			});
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
			checkSpec(source, t, p);
		}
		if (t.binding() == FeatureType.Binding.BOUND && t.attachesTo().isEmpty()) {
			throw new RegistryException(source, "Type " + t.id() + " is 'bound' but names no parent (attachesTo)");
		}
		types.put(t.id(), t);
		typeSource.put(t.id(), source);
	}

	private void checkSpec(String source, FeatureType t, FeatureType.ParamSpec p) {
		String where = "Type " + t.id() + ", parameter " + p.name() + ": ";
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
		for (FeatureType t : types.values()) {
			for (String a : t.attachesTo()) {
				if (!a.startsWith("tag:") && !types.containsKey(Id.parse(a))) {
					throw new RegistryException(typeSource.get(t.id()), "Type " + t.id() + ": attachesTo names unknown type " + a);
				}
			}
		}
		for (Stage s : stages.values()) {
			String source = stageSource.get(s.id());
			for (Id f : union(s.readsFields(), s.writesFields())) {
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

	private static Set<Id> union(Set<Id> a, Set<Id> b) {
		Set<Id> r = new TreeSet<>(a);
		r.addAll(b);
		return r;
	}

	/**
	 * Order of the stages: B after A if A writes a field that B reads or writes (with two
	 * writers the stage ID decides), or if B names A in {@code runsAfter}. Ties are broken by ID.
	 */
	private List<Stage> computeOrder() {
		List<Id> ids = new ArrayList<>(stages.keySet());
		Map<Id, Set<Id>> after = new HashMap<>();
		for (Id id : ids) {
			after.put(id, new TreeSet<>());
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
					if (sb.writesFields().contains(f) && a.compareTo(b) < 0) {
						edge = true;
					}
				}
				if (sb.runsAfter().contains(a)) {
					edge = true;
				}
				if (edge) {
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
