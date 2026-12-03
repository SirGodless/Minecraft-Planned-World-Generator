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
 * Alle Registrierungen, sortiert nach ID und damit unabhaengig von der Ladereihenfolge der Erweiterungen
 * (Entwurf, Abschnitt 5). Prueft die Konsistenz und liefert die Stufen in fester Reihenfolge.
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
				throw new RegistryException(e.id().toString(), "Erweiterung ist doppelt geladen");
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

	// ---- Abfragen ----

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

	/** Erweiterung, aus der ein Typ stammt. */
	public String sourceOfType(Id id) {
		return typeSource.getOrDefault(id, "?");
	}

	/** Stufen in der Reihenfolge, in der sie laufen. */
	public List<Stage> stagesInOrder() {
		return order;
	}

	/** Typen, die sich an einen Elternteil dieses Typs haengen duerfen, sortiert nach ID. */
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

	/** Bricht ab, wenn das Dokument eine Erweiterung nennt, die nicht geladen ist. */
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

	// ---- Aufbau ----

	private void addType(String source, FeatureType t) {
		if (types.containsKey(t.id())) {
			throw new RegistryException(source, "Feature-Typ " + t.id() + " ist schon von " + typeSource.get(t.id()) + " registriert");
		}
		Set<String> names = new HashSet<>();
		for (FeatureType.ParamSpec p : t.params()) {
			if (!names.add(p.name())) {
				throw new RegistryException(source, "Typ " + t.id() + ": Parameter " + p.name() + " doppelt");
			}
			checkSpec(source, t, p);
		}
		if (t.binding() == FeatureType.Binding.BOUND && t.attachesTo().isEmpty()) {
			throw new RegistryException(source, "Typ " + t.id() + " ist 'bound', nennt aber kein Elternteil (attachesTo)");
		}
		types.put(t.id(), t);
		typeSource.put(t.id(), source);
	}

	private void checkSpec(String source, FeatureType t, FeatureType.ParamSpec p) {
		String where = "Typ " + t.id() + ", Parameter " + p.name() + ": ";
		if (p.min() != null && p.max() != null && p.min() > p.max()) {
			throw new RegistryException(source, where + "Mindestwert groesser als Hoechstwert");
		}
		if (p.defaultValue() == null) {
			throw new RegistryException(source, where + "Standardwert fehlt");
		}
		if (!Validation.kindMatches(p.kind(), p.defaultValue())) {
			throw new RegistryException(source, where + "Standardwert hat die falsche Art");
		}
		Double v = Validation.numeric(p.defaultValue());
		if (v != null && ((p.min() != null && v < p.min()) || (p.max() != null && v > p.max()))) {
			throw new RegistryException(source, where + "Standardwert liegt ausserhalb der Grenzen");
		}
		if (p.kind() == FeatureType.ParamKind.CHOICE) {
			if (p.choices().isEmpty() || !(p.defaultValue() instanceof ParamValue.Choice c) || !p.choices().contains(c.value())) {
				throw new RegistryException(source, where + "Auswahl leer oder Standardwert nicht in der Auswahl");
			}
		}
	}

	private void addField(String source, FieldDef f) {
		if (fields.containsKey(f.id())) {
			throw new RegistryException(source, "Feld " + f.id() + " ist schon von " + fieldSource.get(f.id()) + " registriert");
		}
		fields.put(f.id(), f);
		fieldSource.put(f.id(), source);
	}

	private void addStage(String source, Stage s) {
		if (stages.containsKey(s.id())) {
			throw new RegistryException(source, "Stufe " + s.id() + " ist schon von " + stageSource.get(s.id()) + " registriert");
		}
		stages.put(s.id(), s);
		stageSource.put(s.id(), source);
	}

	private void checkConsistency() {
		for (FeatureType t : types.values()) {
			for (String a : t.attachesTo()) {
				if (!a.startsWith("tag:") && !types.containsKey(Id.parse(a))) {
					throw new RegistryException(typeSource.get(t.id()), "Typ " + t.id() + ": attachesTo nennt unbekannten Typ " + a);
				}
			}
		}
		for (Stage s : stages.values()) {
			String source = stageSource.get(s.id());
			for (Id f : union(s.readsFields(), s.writesFields())) {
				if (!fields.containsKey(f)) {
					throw new RegistryException(source, "Stufe " + s.id() + " nennt unbekanntes Feld " + f);
				}
			}
			for (Id a : s.runsAfter()) {
				if (!stages.containsKey(a)) {
					throw new RegistryException(source, "Stufe " + s.id() + " soll nach unbekannter Stufe " + a + " laufen");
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
	 * Reihenfolge der Stufen: B nach A, wenn A ein Feld schreibt, das B liest oder schreibt (bei zwei
	 * Schreibern entscheidet die Stufen-ID), oder wenn B {@code runsAfter} A nennt. Bei Gleichstand gilt die ID.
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
					"Zyklus zwischen Stufen: " + String.join(", ", cyc));
		}
		return List.copyOf(result);
	}
}
