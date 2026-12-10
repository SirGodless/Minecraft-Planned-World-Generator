package io.github.sirgodless.plannedworld.core.resolve;

import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.api.LocalizedText;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.condition.Condition;
import io.github.sirgodless.plannedworld.api.condition.ConditionContext;
import io.github.sirgodless.plannedworld.api.condition.ConditionResult;
import io.github.sirgodless.plannedworld.api.field.FieldGrid;
import io.github.sirgodless.plannedworld.api.field.StandardFields;
import io.github.sirgodless.plannedworld.api.generate.PlotContext;
import io.github.sirgodless.plannedworld.api.generate.Rng;
import io.github.sirgodless.plannedworld.api.model.ConditionSpec;
import io.github.sirgodless.plannedworld.api.model.Feature;
import io.github.sirgodless.plannedworld.api.model.FeatureIndex;
import io.github.sirgodless.plannedworld.api.model.FeatureType;
import io.github.sirgodless.plannedworld.api.model.Geometry;
import io.github.sirgodless.plannedworld.api.model.NeedSpec;
import io.github.sirgodless.plannedworld.api.model.PlacedFeature;
import io.github.sirgodless.plannedworld.api.model.PlanDocument;
import io.github.sirgodless.plannedworld.api.model.Plot;
import io.github.sirgodless.plannedworld.api.model.PlotRequest;
import io.github.sirgodless.plannedworld.api.model.PlotSpec;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.api.model.ResolvedPlan;
import io.github.sirgodless.plannedworld.api.stage.StageContext;
import io.github.sirgodless.plannedworld.core.condition.TerrainView;
import io.github.sirgodless.plannedworld.core.registry.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.util.GridIndex;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves conditions, dependencies and plots (design doc, sections 6 to 9).
 *
 * <p>Rules: conditions are evaluated at the position of the feature. If they fail (or a dependency cannot
 * be satisfied), a hand-placed or {@code mustHave} feature stays with a warning, any other generated feature is
 * "not generated". A dependency looks for a feature of the needed type in the same parent and creates it as a
 * generated child if it is missing (it needs a plot provider in the parent). The plots of the fixed children are reserved first, then the
 * rest is placed in the order: dependencies first, then priority (higher first), then ID. Reservations remain
 * even if a feature turns out not to be generated, so that the layout does not depend on the result.
 */
final class Resolver {

	/** Maximum depth of chained dependencies. */
	static final int MAX_NEED_DEPTH = 8;

	private static final String SOURCE = "core";
	private static final String GENERATOR = "plannedworld:needs";

	private final StageContext ctx;
	private final ExtensionRegistry reg;
	private final GridIndex inputIndex;
	private final PlanDocument doc;
	private final TerrainView terrain;
	private final Map<String, Node> byId = new HashMap<>();
	/** Top-level features that are areas of a tier: candidates for the containment of other features. */
	private final List<Node> areas = new ArrayList<>();

	private enum Status { ACTIVE, NOT_GENERATED }

	private final class Node {
		Feature feature;
		final Node parent;
		final FeatureType type;
		Geometry abs;
		Status status;
		boolean created;
		boolean evaluating;
		double weight = 1;
		Plot plot;
		/** Area feature (continent, landform) that contains this feature, assigned by containment; {@code null} if none. */
		Node area;
		final List<Node> children = new ArrayList<>();
		final List<Plot> taken = new ArrayList<>();

		Node(Feature feature, Node parent, FeatureType type, Geometry abs) {
			this.feature = feature;
			this.parent = parent;
			this.type = type;
			this.abs = abs;
		}

		String id() {
			return feature == null ? null : feature.id();
		}

		double x() {
			return abs.anchorX();
		}

		double z() {
			return abs.anchorZ();
		}

		int priority() {
			return type == null ? 0 : type.priority();
		}
	}

	Resolver(StageContext ctx, ExtensionRegistry reg, GridIndex inputIndex) {
		this.ctx = ctx;
		this.reg = reg;
		this.inputIndex = inputIndex;
		this.doc = ctx.document();
		this.terrain = new TerrainView(doc.dimensions().seaLevel(), field(StandardFields.HEIGHT), field(StandardFields.TERRAIN_TARGET),
				field(StandardFields.TERRAIN_WEIGHT), field(StandardFields.WATER_LEVEL));
	}

	private FieldGrid field(Id id) {
		return reg.field(id).isPresent() ? ctx.field(id) : null;
	}

	// ---- run ----

	ResolvedPlan resolve() {
		Node root = new Node(null, null, null, new Geometry.PointGeom(0, 0));
		root.status = Status.ACTIVE;
		for (Feature f : doc.features()) {
			root.children.add(build(f, root));
		}
		for (Node c : root.children) {
			if (c.type != null && c.type.tier() != 0 && c.type.geometry() == FeatureType.GeometryKind.POLYGON) {
				areas.add(c);
			}
		}
		processChildren(root, 0);
		markSkipped(root);
		PlanDocument resolvedDoc = doc.withFeatures(root.children.stream().map(Resolver::rebuild).toList());
		GridIndex index = GridIndex.build(resolvedDoc, reg);
		List<ResolvedFeature> all = new ArrayList<>();
		collect(root, index, all);
		all.sort(Comparator.comparing(r -> r.placed().feature().id()));
		return new ResolvedPlan(resolvedDoc, index, all);
	}

	private Node build(Feature f, Node parent) {
		Geometry abs = Geometry.worldAbsolute(f.geometry(), parent.x(), parent.z());
		Node n = new Node(f, parent, reg.type(f.type()).orElse(null), abs);
		byId.put(f.id(), n);
		for (Feature c : f.children()) {
			n.children.add(build(c, n));
		}
		return n;
	}

	private static Feature rebuild(Node n) {
		return n.feature.withChildren(n.children.stream().map(Resolver::rebuild).toList());
	}

	private void collect(Node n, GridIndex index, List<ResolvedFeature> out) {
		for (Node c : n.children) {
			PlacedFeature placed = index.byId(c.id()).orElseThrow();
			out.add(new ResolvedFeature(placed, c.status == Status.ACTIVE ? ResolvedFeature.Status.ACTIVE : ResolvedFeature.Status.NOT_GENERATED,
					c.created, c.weight, Optional.ofNullable(c.plot), Optional.ofNullable(c.area).map(Node::id)));
			collect(c, index, out);
		}
	}

	/** Children below a feature that does not exist do not exist either. */
	private void markSkipped(Node n) {
		for (Node c : n.children) {
			if (c.status == null) {
				c.status = Status.NOT_GENERATED;
				ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, c.id(), SOURCE,
						LocalizedText.of("resolve.parent_not_generated", c.id(), n.id())));
			}
			markSkipped(c);
		}
	}

	// ---- evaluation ----

	private void processChildren(Node n, int depth) {
		for (Node c : n.children) {
			if (c.type != null && c.type.plot() != null) {
				PlotSpec spec = c.type.plot();
				Plot p = new Plot(c.x(), c.z(), spec.radiusOf(c.type, c.feature), spec.kind());
				c.plot = p;
				n.taken.add(p);
			}
		}
		List<Node> order = new ArrayList<>(n.children);
		order.sort(Comparator.<Node>comparingInt(c -> -c.priority()).thenComparing(Node::id));
		for (Node c : order) {
			evaluate(c, depth);
		}
	}

	private void evaluate(Node n, int depth) {
		if (n.status != null) {
			return;
		}
		n.evaluating = true;
		FeatureType type = n.type;
		if (type == null) {
			n.status = Status.ACTIVE;
		} else if (isBlocked(type)) {
			n.status = Status.NOT_GENERATED;
		} else {
			LocalizedText failure = assignArea(n, depth);
			ConditionResult r = failure == null ? evaluateConditions(n, n.x(), n.z()) : null;
			if (r != null && r.ok()) {
				n.weight = r.weight();
			} else if (r != null) {
				failure = r.reason();
			}
			if (failure == null) {
				failure = satisfyNeeds(n, depth);
			}
			if (failure == null) {
				n.status = Status.ACTIVE;
			} else if (n.feature.origin().kind() == Feature.OriginKind.GENERATED && !n.feature.mustHave()) {
				n.status = Status.NOT_GENERATED;
				ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, n.id(), SOURCE, wrap("resolve.not_generated", n.id(), failure)));
			} else {
				n.status = Status.ACTIVE;
				ctx.messages().add(Message.warning(n.id(), SOURCE, wrap("resolve.not_met", n.id(), failure)));
			}
		}
		n.evaluating = false;
		if (n.status == Status.ACTIVE) {
			processChildren(n, depth);
		}
	}

	/**
	 * A top-level point feature of a tier lies in the area of a higher level that contains it: the most specific one (highest
	 * tier, then smallest bounds). It is removed with it: if that area does not exist, the feature fails (a generated one is not
	 * generated, a hand-placed one stays with a warning). Without an area (in the ocean) there is no parent. Returns the reason
	 * of a failure, otherwise {@code null}.
	 */
	private LocalizedText assignArea(Node n, int depth) {
		if (n.parent == null || n.parent.feature != null || n.type == null || n.type.tier() == 0
				|| n.type.geometry() != FeatureType.GeometryKind.POINT) {
			return null;
		}
		Node best = null;
		for (Node a : areas) {
			if (a == n || a.type.tier() >= n.type.tier()
					|| !io.github.sirgodless.plannedworld.api.math.GeometryMath.contains(a.abs, n.x(), n.z())) {
				continue;
			}
			if (best == null || moreSpecific(a, best)) {
				best = a;
			}
		}
		n.area = best;
		if (best == null) {
			return null;
		}
		if (!best.evaluating) {
			evaluate(best, depth);
		}
		if (best.status == Status.NOT_GENERATED) {
			return LocalizedText.of("resolve.area_not_generated", n.id(), best.id());
		}
		return null;
	}

	private static boolean moreSpecific(Node a, Node b) {
		if (a.type.tier() != b.type.tier()) {
			return a.type.tier() > b.type.tier();
		}
		double areaA = (a.abs.bounds().maxX() - a.abs.bounds().minX()) * (a.abs.bounds().maxZ() - a.abs.bounds().minZ());
		double areaB = (b.abs.bounds().maxX() - b.abs.bounds().minX()) * (b.abs.bounds().maxZ() - b.abs.bounds().minZ());
		if (areaA != areaB) {
			return areaA < areaB;
		}
		return a.id().compareTo(b.id()) < 0;
	}

	private boolean isBlocked(FeatureType t) {
		return doc.blocked().contains(t.id().toString()) || doc.blocked().contains(t.id().namespace())
				|| doc.blocked().contains(t.id().namespace() + ":*");
	}

	/** Reason as the text {@code key(featureId, reasonKey, reasonArgs...)}. */
	private static LocalizedText wrap(String key, String featureId, LocalizedText reason) {
		List<String> args = new ArrayList<>();
		args.add(featureId);
		args.add(reason.key());
		args.addAll(reason.args());
		return new LocalizedText(key, args);
	}

	private LocalizedText satisfyNeeds(Node n, int depth) {
		for (NeedSpec need : n.type.needs()) {
			List<Node> candidates = new ArrayList<>();
			for (Node s : n.parent.children) {
				if (s != n && s.type != null && s.type.id().equals(need.type())) {
					candidates.add(s);
				}
			}
			candidates.sort(Comparator.comparing(Node::id));
			if (!candidates.isEmpty()) {
				boolean ok = false;
				for (Node c : candidates) {
					if (c.evaluating) {
						continue;
					}
					evaluate(c, depth);
					ok |= c.status == Status.ACTIVE;
				}
				if (!ok) {
					return new LocalizedText("resolve.need_failed", List.of(n.id(), need.type().toString(), "resolve.need_not_generated"));
				}
				continue;
			}
			if (!need.createIfMissing()) {
				return new LocalizedText("resolve.need_failed", List.of(n.id(), need.type().toString(), "resolve.need_missing"));
			}
			LocalizedText problem = create(n.parent, reg.type(need.type()).orElseThrow(), depth + 1);
			if (problem != null) {
				return wrap("resolve.need_failed", n.id(), new LocalizedText("resolve.need_cannot_create",
						List.of(need.type().toString(), problem.key())));
			}
		}
		return null;
	}

	/** Creates a generated child of the needed type. Returns {@code null} on success, otherwise the reason. */
	private LocalizedText create(Node parent, FeatureType type, int depth) {
		if (depth > MAX_NEED_DEPTH) {
			return LocalizedText.of("resolve.too_deep");
		}
		if (parent.type == null || parent.type.plots() == null) {
			return LocalizedText.of("resolve.no_plot_provider");
		}
		if (!parent.type.accepts(type)) {
			return LocalizedText.of("resolve.not_attachable");
		}
		if (type.geometry() != FeatureType.GeometryKind.POINT) {
			return LocalizedText.of("resolve.cannot_create");
		}
		String id = parent.id() + "/" + type.id().name();
		for (int i = 2; byId.containsKey(id); i++) {
			id = parent.id() + "/" + type.id().name() + "#" + i;
		}
		Feature f = Feature.create(id, type.id(), new Geometry.PointGeom(0, 0)).withOrigin(Feature.Origin.generated(GENERATOR));
		Node c = new Node(f, parent, type, new Geometry.PointGeom(0, 0));
		c.created = true;
		PlotSpec spec = type.plot();
		double radius = spec == null ? 0 : spec.radiusOf(type, f);
		PlotRequest request = new PlotRequest(id, type.id(), spec == null ? PlotSpec.of("default", 0, 0, 0) : spec, radius);
		Optional<Plot> plot = parent.type.plots().place(new PlotCtx(parent, c, request));
		if (plot.isEmpty()) {
			ctx.messages().add(new Message(Message.Severity.NOT_GENERATED, id, SOURCE,
					LocalizedText.of("resolve.no_plot", id, parent.id())));
			return LocalizedText.of("resolve.no_plot");
		}
		Plot p = plot.get();
		c.feature = f.withGeometry(new Geometry.PointGeom(p.x() - parent.x(), p.z() - parent.z()));
		c.abs = new Geometry.PointGeom(p.x(), p.z());
		c.plot = p;
		parent.taken.add(p);
		parent.children.add(c);
		byId.put(id, c);
		evaluate(c, depth);
		if (c.status != Status.ACTIVE) {
			return LocalizedText.of("resolve.need_not_generated");
		}
		return null;
	}

	private ConditionResult evaluateConditions(Node n, double x, double z) {
		double w = 1;
		for (ConditionSpec spec : n.type.conditionsOf(n.feature)) {
			ConditionResult r = eval(spec, n, x, z);
			if (!r.ok()) {
				return r;
			}
			w *= r.weight();
		}
		return ConditionResult.pass(w);
	}

	private ConditionResult eval(ConditionSpec spec, Node n, double x, double z) {
		Condition c = reg.condition(spec.type()).orElseThrow(() -> new IllegalStateException("Unknown condition " + spec.type()));
		return c.evaluate(new CondCtx(c, n, x, z), spec);
	}

	// ---- terrain access ----

	private double ground(double x, double z) {
		return terrain.ground(x, z);
	}

	private boolean underwater(double x, double z) {
		return terrain.underwater(x, z);
	}

	// ---- contexts ----

	private final class CondCtx implements ConditionContext {
		private final Condition condition;
		private final Node node;
		private final double x;
		private final double z;

		CondCtx(Condition condition, Node node, double x, double z) {
			this.condition = condition;
			this.node = node;
			this.x = x;
			this.z = z;
		}

		@Override
		public PlacedFeature subject() {
			Geometry g = x == node.x() && z == node.z() ? node.abs : node.abs.translated(x - node.x(), z - node.z());
			return new PlacedFeature(node.feature, g, g.bounds(), node.parent.id());
		}

		@Override
		public FeatureType subjectType() {
			return node.type;
		}

		@Override
		public double x() {
			return x;
		}

		@Override
		public double z() {
			return z;
		}

		@Override
		public long seed() {
			return ctx.seed();
		}

		@Override
		public PlanDocument document() {
			return doc;
		}

		@Override
		public FeatureIndex features() {
			return inputIndex;
		}

		@Override
		public FieldGrid field(Id id) {
			if (!condition.readsFields().contains(id)) {
				throw new IllegalStateException("Condition " + condition.id() + " accesses the undeclared field " + id);
			}
			return ctx.field(id);
		}

		@Override
		public double groundHeight(double px, double pz) {
			return ground(px, pz);
		}

		@Override
		public boolean underwater(double px, double pz) {
			return Resolver.this.underwater(px, pz);
		}

		@Override
		public Optional<FeatureType> featureType(Id id) {
			return reg.type(id);
		}

		@Override
		public ConditionResult evaluate(ConditionSpec spec) {
			return eval(spec, node, x, z);
		}
	}

	private final class PlotCtx implements PlotContext {
		private final Node parent;
		private final Node child;
		private final PlotRequest request;

		PlotCtx(Node parent, Node child, PlotRequest request) {
			this.parent = parent;
			this.child = child;
			this.request = request;
		}

		@Override
		public PlacedFeature parent() {
			return new PlacedFeature(parent.feature, parent.abs, parent.abs.bounds(), parent.parent.id());
		}

		@Override
		public FeatureType parentType() {
			return parent.type;
		}

		@Override
		public PlotRequest request() {
			return request;
		}

		@Override
		public List<Plot> taken() {
			return List.copyOf(parent.taken);
		}

		@Override
		public long seed() {
			return ctx.seed();
		}

		@Override
		public Rng rng() {
			return ctx.randomFor(request.featureId());
		}

		@Override
		public FieldGrid field(Id id) {
			if (!parent.type.plots().readsFields().contains(id)) {
				throw new IllegalStateException("The plot provider of " + parent.type.id() + " accesses the undeclared field " + id);
			}
			return ctx.field(id);
		}

		@Override
		public double groundHeight(double x, double z) {
			return ground(x, z);
		}

		@Override
		public boolean underwater(double x, double z) {
			return Resolver.this.underwater(x, z);
		}

		@Override
		public boolean conditionsHold(double x, double z) {
			return evaluateConditions(child, x, z).ok();
		}
	}
}
