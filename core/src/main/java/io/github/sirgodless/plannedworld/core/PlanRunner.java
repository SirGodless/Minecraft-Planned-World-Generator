package io.github.sirgodless.plannedworld.core;

import io.github.sirgodless.plannedworld.api.FeatureIndex;
import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.FieldGrid;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.Rng;
import io.github.sirgodless.plannedworld.api.Stage;
import io.github.sirgodless.plannedworld.api.StageContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Fuehrt die Stufen in der festen Reihenfolge ueber ein Dokument aus. Prueft vorher die Erweiterungen und
 * das Dokument. Ohne Fehler im Dokument entstehen Felder und Meldungen, sonst gibt es eine Ausnahme.
 */
public final class PlanRunner {

	private PlanRunner() {
	}

	public static PlanResult run(PlanDocument doc, ExtensionRegistry reg, int threads) {
		reg.requireExtensions(doc);
		List<Message> messages = new ArrayList<>(DocumentValidator.validate(doc, reg));
		if (DocumentValidator.hasErrors(messages)) {
			throw new PlanValidationException(messages);
		}
		GridIndex index = GridIndex.build(doc, reg);
		TreeMap<Id, TiledField> fields = new TreeMap<>();
		for (FieldDef def : reg.fields()) {
			fields.put(def.id(), new TiledField(def, doc.worldSize(), threads));
		}
		List<Id> order = new ArrayList<>();
		for (Stage stage : reg.stagesInOrder()) {
			order.add(stage.id());
			stage.run(new Context(doc, index, fields, stage, messages, reg));
		}
		return new PlanResult(fields, messages, order, index, DocumentCodec.checksum(doc));
	}

	private record Context(PlanDocument doc, GridIndex index, TreeMap<Id, TiledField> fields, Stage stage, List<Message> out, ExtensionRegistry reg)
			implements StageContext {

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
		public FieldGrid field(Id id) {
			Set<Id> allowed = new TreeSet<>(stage.readsFields());
			allowed.addAll(stage.writesFields());
			if (!allowed.contains(id)) {
				throw new IllegalStateException("Stufe " + stage.id() + " greift auf das nicht deklarierte Feld " + id + " zu");
			}
			return fields.get(id);
		}

		@Override
		public Rng randomFor(String featureId) {
			return SplitMixRng.forFeature(doc.seed(), featureId);
		}

		@Override
		public Rng randomForStage() {
			return SplitMixRng.forStage(doc.seed(), stage.id().toString());
		}

		@Override
		public java.util.Optional<io.github.sirgodless.plannedworld.api.FeatureType> featureType(Id id) {
			return reg.type(id);
		}

		@Override
		public MessageSink messages() {
			return out::add;
		}
	}
}
