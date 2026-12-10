package io.github.sirgodless.plannedworld.core.run;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.field.FieldDef;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import io.github.sirgodless.plannedworld.api.stage.Stage;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.api.stage.StandardStages;
import io.github.sirgodless.plannedworld.core.bake.TiledField;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.DocumentValidator;
import io.github.sirgodless.plannedworld.core.document.PlanValidationException;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.resolve.ResolveStage;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import io.github.sirgodless.plannedworld.core.util.SplitMixRng;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Runs the stages in the fixed order over a document. Checks the extensions and
 * the document beforehand. Without errors in the document, fields and messages are produced, otherwise an exception is thrown.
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
		ResolvedPlan[] resolved = new ResolvedPlan[1];
		for (Stage stage : reg.stagesInOrder()) {
			order.add(stage.id());
			Context context = new Context(doc, index, fields, stage, messages, reg, resolved);
			if (stage instanceof ResolveStage resolveStage) {
				resolved[0] = resolveStage.resolve(context, index);
			} else {
				stage.run(context);
			}
		}
		return new PlanResult(fields, messages, order, index, DocumentCodec.checksum(doc), resolved[0]);
	}

	private record Context(PlanDocument doc, GridIndex index, TreeMap<Id, TiledField> fields, Stage stage, List<Message> out, ExtensionRegistry reg,
			ResolvedPlan[] resolvedBox) implements StageContext {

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
			allowed.addAll(stage.observesFields());
			if (!allowed.contains(id)) {
				throw new IllegalStateException("Stage " + stage.id() + " accesses the undeclared field " + id);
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
		public java.util.Optional<io.github.sirgodless.plannedworld.api.model.FeatureType> featureType(Id id) {
			return reg.type(id);
		}

		@Override
		public ResolvedPlan resolved() {
			if (resolvedBox[0] == null) {
				throw new IllegalStateException("Stage " + stage.id() + " asks for the resolution before " + StandardStages.RESOLVE
						+ " has run (add it to runsAfter)");
			}
			return resolvedBox[0];
		}

		@Override
		public MessageSink messages() {
			return out::add;
		}
	}
}
