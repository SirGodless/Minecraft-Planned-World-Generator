package io.github.sirgodless.plannedworld.core.raster;

import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.model.Box;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the {@link MapFeature} list from the resolved plan and encodes it in batches for the network. The mod only
 * carries the bytes; format and limits live here.
 */
public final class MapFeatures {

	public static final int MAX_MESSAGES = 5;
	private static final int MAX_TEXT = 300;

	private MapFeatures() {
	}

	/** All features of the resolved plan (children included) in plan order. */
	public static List<MapFeature> of(ResolvedPlan plan, List<Message> messages) {
		Map<String, List<Message>> byFeature = new HashMap<>();
		for (Message m : messages) {
			byFeature.computeIfAbsent(m.featureId(), k -> new ArrayList<>()).add(m);
		}
		List<MapFeature> out = new ArrayList<>(plan.all().size());
		for (ResolvedFeature r : plan.all()) {
			out.add(of(r, byFeature.getOrDefault(r.placed().feature().id(), List.of())));
		}
		return out;
	}

	static MapFeature of(ResolvedFeature r, List<Message> msgs) {
		Feature f = r.placed().feature();
		Box b = r.placed().bounds();
		MapFeature.Status status = MapFeature.Status.ACTIVE;
		if (!r.active()) {
			status = MapFeature.Status.NOT_GENERATED;
		} else {
			for (Message m : msgs) {
				if (m.severity() != Message.Severity.NOT_GENERATED) {
					status = MapFeature.Status.WARNING;
					break;
				}
			}
		}
		List<String> texts = new ArrayList<>();
		for (Message m : msgs) {
			if (texts.size() == MAX_MESSAGES) {
				break;
			}
			String t = m.text().args().isEmpty() ? m.text().key() : m.text().key() + " " + String.join(" ", m.text().args());
			texts.add(cut(t));
		}
		MapFeature.ShapeKind kind;
		float[] shape;
		switch (r.placed().geometry()) {
			case Geometry.PointGeom p -> {
				kind = MapFeature.ShapeKind.POINT;
				shape = new float[] {(float) p.x(), (float) p.z()};
			}
			case Geometry.Polyline l -> {
				kind = MapFeature.ShapeKind.LINE;
				shape = new float[l.vertices().size() * 2];
				for (int i = 0; i < l.vertices().size(); i++) {
					shape[2 * i] = (float) l.vertices().get(i).x();
					shape[2 * i + 1] = (float) l.vertices().get(i).z();
				}
			}
			case Geometry.Polygon pg -> {
				kind = MapFeature.ShapeKind.POLYGON;
				shape = new float[pg.ring().size() * 2];
				for (int i = 0; i < pg.ring().size(); i++) {
					shape[2 * i] = (float) pg.ring().get(i).x();
					shape[2 * i + 1] = (float) pg.ring().get(i).z();
				}
			}
		}
		MapFeature.MapPlot plot = null;
		if (r.plot().isPresent()) {
			Plot p = r.plot().get();
			plot = new MapFeature.MapPlot((float) p.x(), (float) p.z(), (float) p.radius(), cut(p.kind()));
		}
		String parent = r.placed().parentId() == null ? "" : r.placed().parentId();
		return new MapFeature(f.id(), f.type().toString(), parent, status, r.created(),
				f.origin().kind() == Feature.OriginKind.GENERATED, (float) r.weight(),
				(float) b.minX(), (float) b.minZ(), (float) b.maxX(), (float) b.maxZ(), kind, shape, plot, texts);
	}

	private static String cut(String s) {
		return s.length() <= MAX_TEXT ? s : s.substring(0, MAX_TEXT);
	}

	/** Splits the features into blocks of at most {@code maxBytes} (a single larger feature gets its own block). */
	public static List<byte[]> encode(List<MapFeature> features, int maxBytes) {
		List<byte[]> out = new ArrayList<>();
		ByteArrayOutputStream cur = new ByteArrayOutputStream();
		int count = 0;
		for (MapFeature f : features) {
			byte[] one = encodeOne(f);
			if (count > 0 && cur.size() + one.length > maxBytes) {
				out.add(finish(cur, count));
				cur = new ByteArrayOutputStream();
				count = 0;
			}
			cur.writeBytes(one);
			count++;
		}
		if (count > 0) {
			out.add(finish(cur, count));
		}
		return out;
	}

	private static byte[] finish(ByteArrayOutputStream body, int count) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(body.size() + 4);
		try (DataOutputStream d = new DataOutputStream(out)) {
			d.writeInt(count);
			body.writeTo(d);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private static byte[] encodeOne(MapFeature f) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(128);
		try (DataOutputStream d = new DataOutputStream(bytes)) {
			d.writeUTF(f.id());
			d.writeUTF(f.type());
			d.writeUTF(f.parentId());
			d.writeByte(f.status().ordinal());
			d.writeByte((f.created() ? 1 : 0) | (f.generated() ? 2 : 0));
			d.writeFloat(f.weight());
			d.writeFloat(f.minX());
			d.writeFloat(f.minZ());
			d.writeFloat(f.maxX());
			d.writeFloat(f.maxZ());
			d.writeByte(f.shapeKind().ordinal());
			float[] shape = f.shape();
			d.writeInt(shape.length);
			for (float v : shape) {
				d.writeFloat(v);
			}
			if (f.plot() == null) {
				d.writeBoolean(false);
			} else {
				d.writeBoolean(true);
				d.writeFloat(f.plot().x());
				d.writeFloat(f.plot().z());
				d.writeFloat(f.plot().radius());
				d.writeUTF(f.plot().kind());
			}
			d.writeByte(f.messages().size());
			for (String m : f.messages()) {
				d.writeUTF(m);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return bytes.toByteArray();
	}

	/** Reads a block written by {@link #encode}. Throws {@link IllegalArgumentException} if the bytes are damaged. */
	public static List<MapFeature> decode(byte[] block) {
		try (DataInputStream d = new DataInputStream(new ByteArrayInputStream(block))) {
			int count = d.readInt();
			if (count < 0 || count > block.length) {
				throw new IllegalArgumentException("Feature count " + count);
			}
			List<MapFeature> out = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				String id = d.readUTF();
				String type = d.readUTF();
				String parent = d.readUTF();
				MapFeature.Status status = MapFeature.Status.values()[d.readUnsignedByte() % MapFeature.Status.values().length];
				int flags = d.readUnsignedByte();
				float weight = d.readFloat();
				float minX = d.readFloat();
				float minZ = d.readFloat();
				float maxX = d.readFloat();
				float maxZ = d.readFloat();
				int kindOrdinal = d.readUnsignedByte();
				if (kindOrdinal >= MapFeature.ShapeKind.values().length) {
					throw new IllegalArgumentException("Shape kind " + kindOrdinal);
				}
				int n = d.readInt();
				if (n < 2 || n % 2 != 0 || n > block.length) {
					throw new IllegalArgumentException("Shape with " + n + " values");
				}
				float[] shape = new float[n];
				for (int k = 0; k < n; k++) {
					shape[k] = d.readFloat();
				}
				MapFeature.MapPlot plot = null;
				if (d.readBoolean()) {
					plot = new MapFeature.MapPlot(d.readFloat(), d.readFloat(), d.readFloat(), d.readUTF());
				}
				int m = d.readUnsignedByte();
				List<String> msgs = new ArrayList<>(m);
				for (int k = 0; k < m; k++) {
					msgs.add(d.readUTF());
				}
				out.add(new MapFeature(id, type, parent, status, (flags & 1) != 0, (flags & 2) != 0, weight, minX, minZ, maxX, maxZ,
						MapFeature.ShapeKind.values()[kindOrdinal], shape, plot, msgs));
			}
			if (d.available() != 0) {
				throw new IllegalArgumentException("Bytes left after the last feature");
			}
			return out;
		} catch (IOException e) {
			throw new IllegalArgumentException("Damaged feature block: " + e.getMessage(), e);
		}
	}
}
