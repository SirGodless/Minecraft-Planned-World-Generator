package io.github.sirgodless.plannedworld.base;

import io.github.sirgodless.plannedworld.api.Contribution;
import io.github.sirgodless.plannedworld.api.FeatureIndex;
import io.github.sirgodless.plannedworld.api.FeatureType;
import io.github.sirgodless.plannedworld.api.FieldGrid;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.MessageSink;
import io.github.sirgodless.plannedworld.api.PlanDocument;
import io.github.sirgodless.plannedworld.api.Rng;
import io.github.sirgodless.plannedworld.api.ShapeContext;
import io.github.sirgodless.plannedworld.api.StageContext;
import io.github.sirgodless.plannedworld.api.StandardFields;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Sicht der Formstufe fuer die Shaper. Schreibzugriffe eines Features landen zuerst in einem Puffer und
 * werden erst nach seinem Erfolg uebernommen: Scheitert ein Shaper, bleibt vom Feature nichts im Gelaende
 * (Entwurf, Abschnitt 16, Punkt 14). Lesezugriffe sehen nur Features, die vorher fertig geworden sind.
 */
final class ShapeContextImpl implements ShapeContext {

	private final StageContext stage;
	private final FieldGrid height;
	private final FieldGrid target;
	private final FieldGrid weight;
	private final FieldGrid protect;
	private final FieldGrid water;
	private final FieldGrid surface;
	private final double half;
	private final long size;
	private final Map<String, Map<String, Double>> attributes = new HashMap<>();

	// Puffer des aktuellen Features
	private int cCount;
	private int[] cx = new int[256];
	private int[] cz = new int[256];
	private byte[] ckind = new byte[256];
	private double[] cvalue = new double[256];
	private double[] cweight = new double[256];
	private double[] chard = new double[256];
	private int wCount;
	private int[] wx = new int[64];
	private int[] wz = new int[64];
	private int[] wlevel = new int[64];
	private int sCount;
	private int[] sx = new int[64];
	private int[] sz = new int[64];
	private int[] sblock = new int[64];
	private final Map<String, Double> pendingAttributes = new HashMap<>();
	private String current;

	ShapeContextImpl(StageContext stage) {
		this.stage = stage;
		this.height = stage.field(StandardFields.HEIGHT);
		this.target = stage.field(StandardFields.TERRAIN_TARGET);
		this.weight = stage.field(StandardFields.TERRAIN_WEIGHT);
		this.protect = stage.field(StandardFields.TERRAIN_PROTECT);
		this.water = stage.field(StandardFields.WATER_LEVEL);
		this.surface = stage.field(StandardFields.SURFACE);
		this.size = stage.worldSize();
		this.half = size / 2.0;
	}

	void begin(String featureId) {
		current = featureId;
		cCount = 0;
		wCount = 0;
		sCount = 0;
		pendingAttributes.clear();
	}

	void discard() {
		cCount = 0;
		wCount = 0;
		sCount = 0;
		pendingAttributes.clear();
	}

	/** Uebernimmt den Puffer in die Felder. */
	void commit() {
		for (int i = 0; i < cCount; i++) {
			apply(cx[i], cz[i], ckind[i], cvalue[i], cweight[i], chard[i]);
		}
		for (int i = 0; i < wCount; i++) {
			int a = index(wx[i]);
			int b = index(wz[i]);
			if (inside(a, b) && water.get(a, b) == StandardFields.NO_WATER) {
				water.set(a, b, wlevel[i]);
			}
		}
		for (int i = 0; i < sCount; i++) {
			int a = index(sx[i]);
			int b = index(sz[i]);
			if (inside(a, b) && surface.get(a, b) == 0) {
				surface.set(a, b, sblock[i]);
			}
		}
		if (!pendingAttributes.isEmpty()) {
			attributes.computeIfAbsent(current, k -> new HashMap<>()).putAll(pendingAttributes);
		}
		pendingAttributes.clear();
	}

	private int index(int blockCoord) {
		return (int) Math.floor(blockCoord + 0.5 + half);
	}

	private boolean inside(int a, int b) {
		return a >= 0 && b >= 0 && a < weight.cellsPerSide() && b < weight.cellsPerSide();
	}

	/**
	 * Legt einen Beitrag ueber das bisherige Gelaende (Mal-Reihenfolge: hohe Prioritaet zuerst, spaetere Features
	 * malen darueber). Schutz haelt spaetere Beitraege ab: Ein weicher Beitrag (Haerte unter 1) wird um den Schutz
	 * der Zelle geschwaecht, ein harter (Haerte 1: Wasserrinne, Kamm) setzt sich gegen weichen Schutz durch und
	 * wird nur von vollem Schutz (1) abgewiesen. Hat sich ein Feature voll durchgesetzt, liegt die Zelle exakt auf
	 * seinem Ziel.
	 */
	private void apply(int x, int z, int kind, double value, double w, double hardness) {
		int a = index(x);
		int b = index(z);
		if (!inside(a, b)) {
			return;
		}
		double p = protect.get(a, b);
		double eff = hardness >= 1 ? (p >= 1 - 1e-9 ? 0 : w) : w * (1 - p);
		if (eff <= 0) {
			return;
		}
		double base = height.sample(x + 0.5, z + 0.5);
		double bigW = weight.get(a, b);
		double bigT = target.get(a, b);
		double ground = bigW == 0 ? base : base * (1 - bigW) + bigT * bigW;
		double t = new Contribution(Contribution.Kind.values()[kind], value, 0, 0).target(ground);
		// ground' = ground * (1 - eff) + t * eff, dargestellt als (Gewicht, Ziel) gegen die Grundhoehe
		double newW = 1 - (1 - bigW) * (1 - eff);
		double newT = (bigT * bigW * (1 - eff) + t * eff) / newW;
		if (eff >= 1 - 1e-12) {
			newW = 1;
			newT = t;
		}
		weight.set(a, b, newW);
		target.set(a, b, newT);
		protect.set(a, b, Math.max(p, eff * hardness));
	}

	@Override
	public long seed() {
		return stage.seed();
	}

	@Override
	public PlanDocument document() {
		return stage.document();
	}

	@Override
	public FeatureIndex features() {
		return stage.features();
	}

	@Override
	public double baseHeight(double x, double z) {
		return height.sample(x, z);
	}

	@Override
	public double groundHeight(double x, double z) {
		double base = height.sample(x, z);
		double w = weight.nearest(x, z);
		if (w == 0) {
			return base;
		}
		return base * (1 - w) + target.nearest(x, z) * w;
	}

	@Override
	public void contribute(int x, int z, Contribution c) {
		if (cCount == cx.length) {
			int n = cCount * 2;
			cx = Arrays.copyOf(cx, n);
			cz = Arrays.copyOf(cz, n);
			ckind = Arrays.copyOf(ckind, n);
			cvalue = Arrays.copyOf(cvalue, n);
			cweight = Arrays.copyOf(cweight, n);
			chard = Arrays.copyOf(chard, n);
		}
		cx[cCount] = x;
		cz[cCount] = z;
		ckind[cCount] = (byte) c.kind().ordinal();
		cvalue[cCount] = c.value();
		cweight[cCount] = c.weight();
		chard[cCount] = c.hardness();
		cCount++;
	}

	@Override
	public void setWater(int x, int z, int level) {
		if (wCount == wx.length) {
			int n = wCount * 2;
			wx = Arrays.copyOf(wx, n);
			wz = Arrays.copyOf(wz, n);
			wlevel = Arrays.copyOf(wlevel, n);
		}
		wx[wCount] = x;
		wz[wCount] = z;
		wlevel[wCount] = level;
		wCount++;
	}

	@Override
	public void setSurface(int x, int z, int block) {
		if (sCount == sx.length) {
			int n = sCount * 2;
			sx = Arrays.copyOf(sx, n);
			sz = Arrays.copyOf(sz, n);
			sblock = Arrays.copyOf(sblock, n);
		}
		sx[sCount] = x;
		sz[sCount] = z;
		sblock[sCount] = block;
		sCount++;
	}

	@Override
	public double protection(int x, int z) {
		int a = index(x);
		int b = index(z);
		return inside(a, b) ? protect.get(a, b) : 1;
	}

	@Override
	public Optional<FeatureType> featureType(Id id) {
		return stage.featureType(id);
	}

	@Override
	public OptionalDouble waterLevel(int x, int z) {
		int a = index(x);
		int b = index(z);
		if (!inside(a, b)) {
			return OptionalDouble.empty();
		}
		double v = water.get(a, b);
		return v == StandardFields.NO_WATER ? OptionalDouble.empty() : OptionalDouble.of(v);
	}

	@Override
	public void setAttribute(String featureId, String key, double value) {
		if (!featureId.equals(current)) {
			throw new IllegalArgumentException("Ein Shaper darf nur Attribute seines eigenen Features setzen");
		}
		pendingAttributes.put(key, value);
	}

	@Override
	public OptionalDouble attribute(String featureId, String key) {
		Map<String, Double> m = attributes.get(featureId);
		return m == null || !m.containsKey(key) ? OptionalDouble.empty() : OptionalDouble.of(m.get(key));
	}

	@Override
	public Rng randomFor(String featureId) {
		return stage.randomFor(featureId);
	}

	@Override
	public MessageSink messages() {
		return stage.messages();
	}
}
