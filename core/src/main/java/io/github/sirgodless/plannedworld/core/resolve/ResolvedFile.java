package io.github.sirgodless.plannedworld.core.resolve;

import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import io.github.sirgodless.plannedworld.core.bake.BakedPlan;
import io.github.sirgodless.plannedworld.core.document.DocumentCodec;
import io.github.sirgodless.plannedworld.core.document.DocumentFormatException;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.util.Bin;
import io.github.sirgodless.plannedworld.core.util.Crc;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The result of the resolution (conditions, dependencies, plots) next to the baked fields: the resolved document with
 * the features that the core created, status, weight and plot per feature, and the messages of the plan run. The
 * file is optional (plans baked before it existed do not have it) and is not part of the checksums: the fields are
 * the plan, this is information about it (debug display, later the building of houses). Layout: magic {@code PWRS},
 * version (2 bytes), fields made of tag, length, content, CRC-32.
 */
public final class ResolvedFile {

	public static final String FILE = "resolved.bin";

	private static final byte[] MAGIC = {'P', 'W', 'R', 'S'};
	private static final int VERSION = 1;
	private static final int T_DOCUMENT = 1;
	private static final int T_FEATURE = 2;
	private static final int T_MESSAGE = 3;

	private ResolvedFile() {
	}

	public static byte[] encode(ResolvedPlan plan, List<Message> messages) {
		Bin.Writer w = new Bin.Writer();
		for (byte b : MAGIC) {
			w.u8(b);
		}
		w.u8(VERSION >>> 8);
		w.u8(VERSION & 0xFF);
		w.field(T_DOCUMENT, DocumentCodec.encode(plan.document()));
		for (ResolvedFeature f : plan.all()) {
			Bin.Writer p = new Bin.Writer();
			p.string(f.placed().feature().id());
			p.u8(f.status().ordinal());
			p.u8(f.created() ? 1 : 0);
			p.f64(f.weight());
			if (f.plot().isPresent()) {
				Plot plot = f.plot().get();
				p.u8(1);
				p.f64(plot.x());
				p.f64(plot.z());
				p.f64(plot.radius());
				p.string(plot.kind());
			} else {
				p.u8(0);
			}
			// Added after version 1 was written; older files end before it
			p.string(f.area().orElse(""));
			w.field(T_FEATURE, p.toBytes());
		}
		for (Message m : messages) {
			Bin.Writer p = new Bin.Writer();
			p.u8(m.severity().ordinal());
			p.string(m.featureId() == null ? "" : m.featureId());
			p.string(m.source() == null ? "" : m.source());
			p.string(m.text().key());
			p.varint(m.text().args().size());
			for (String a : m.text().args()) {
				p.string(a);
			}
			w.field(T_MESSAGE, p.toBytes());
		}
		return Crc.append(w.toBytes());
	}

	public static BakedPlan.Resolution decode(byte[] data, ExtensionRegistry reg) {
		if (!Crc.verify(data)) {
			throw new DocumentFormatException("Resolution is corrupted or truncated");
		}
		Bin.Reader r = new Bin.Reader(data, 0, data.length - 4);
		for (byte b : MAGIC) {
			if (r.u8() != (b & 0xFF)) {
				throw new DocumentFormatException("Not a resolution file");
			}
		}
		int version = (r.u8() << 8) | r.u8();
		if (version != VERSION) {
			throw new DocumentFormatException("Resolution has version " + version);
		}
		PlanDocument doc = null;
		List<byte[]> features = new ArrayList<>();
		List<Message> messages = new ArrayList<>();
		while (r.hasMore()) {
			int tag = (int) r.varint();
			byte[] payload = r.bytes(r.length());
			switch (tag) {
				case T_DOCUMENT -> doc = DocumentCodec.decode(payload);
				case T_FEATURE -> features.add(payload);
				case T_MESSAGE -> messages.add(decodeMessage(new Bin.Reader(payload)));
				default -> {
					// unknown field of a newer version: ignored, this file is information only
				}
			}
		}
		if (doc == null) {
			throw new DocumentFormatException("Resolution without document");
		}
		GridIndex index = GridIndex.build(doc, reg);
		List<ResolvedFeature> all = new ArrayList<>();
		for (byte[] payload : features) {
			Bin.Reader p = new Bin.Reader(payload);
			String id = p.string();
			int status = p.u8();
			boolean created = p.u8() != 0;
			double weight = p.f64();
			Optional<Plot> plot = Optional.empty();
			if (p.u8() != 0) {
				plot = Optional.of(new Plot(p.f64(), p.f64(), p.f64(), p.string()));
			}
			Optional<String> area = Optional.empty();
			if (p.hasMore()) {
				String a = p.string();
				area = a.isEmpty() ? Optional.empty() : Optional.of(a);
			}
			ResolvedFeature.Status[] statuses = ResolvedFeature.Status.values();
			if (status >= statuses.length) {
				throw new DocumentFormatException("Unknown status " + status);
			}
			PlacedFeature placed = index.byId(id).orElseThrow(() -> new DocumentFormatException("Resolution names unknown feature " + id));
			all.add(new ResolvedFeature(placed, statuses[status], created, weight, plot, area));
		}
		return new BakedPlan.Resolution(new ResolvedPlan(doc, index, all), List.copyOf(messages));
	}

	private static Message decodeMessage(Bin.Reader p) {
		int severity = p.u8();
		Message.Severity[] severities = Message.Severity.values();
		if (severity >= severities.length) {
			throw new DocumentFormatException("Unknown severity " + severity);
		}
		String feature = p.string();
		String source = p.string();
		String key = p.string();
		int n = p.count(1);
		List<String> args = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			args.add(p.string());
		}
		return new Message(severities[severity], feature.isEmpty() ? null : feature, source, new LocalizedText(key, args));
	}
}
