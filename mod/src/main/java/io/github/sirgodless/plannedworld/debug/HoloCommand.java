package io.github.sirgodless.plannedworld.debug;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.sirgodless.plannedworld.api.FieldDef;
import io.github.sirgodless.plannedworld.api.Id;
import io.github.sirgodless.plannedworld.core.BakedPlan;
import io.github.sirgodless.plannedworld.core.ExtensionRegistry;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import io.github.sirgodless.plannedworld.worldgen.PlanProvider;
import io.github.sirgodless.plannedworld.worldgen.PlannedChunkGenerator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Optional;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /plannedworld holo ...}: shows what the plan contains as hologram in the world. Debug tool for
 * server operators (permission level gamemaster); changes nothing in the world or the plan.
 *
 * <ul>
 * <li>{@code show [radius]}: bounds, shape and plots of all features around the position, with label and status.
 * <li>{@code field <name> [radius]}: flat colored tiles of a field (blue = low, red = high).
 * <li>{@code follow [radius]}: like {@code show}, but renewed while you move; {@code follow off} stops it.
 * <li>{@code clear}: removes everything again (and stops following).
 * </ul>
 */
public final class HoloCommand {

	static final String LAYER_FEATURES = "features";
	static final String LAYER_FIELD = "field";
	private static final int MAX_PRIMS = 3500;
	/** Fields whose values always lie between 0 and 1. */
	private static final java.util.Set<String> FIXED_RANGE = java.util.Set.of("temperature", "moisture", "terrain_weight", "terrain_protect");
	/** A followed view is renewed after the player moved this far (blocks), checked once per second. */
	private static final double FOLLOW_STEP = 16;

	/** Player who follows with the view: radius and where the view was built last. */
	private record Follow(int radius, ServerLevel level, double x, double z) {
	}

	private static final Map<UUID, Follow> FOLLOWS = new HashMap<>();
	private static PlanProvider.Entry cachedEntry;
	private static BakedPlan.Resolution cachedResolution;

	private HoloCommand() {
	}

	public static void register() {
		HoloSpawner.register();
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			FOLLOWS.clear();
			HoloSpawner.clearAll(server);
		});
		ServerTickEvents.END_SERVER_TICK.register(HoloCommand::tickFollows);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> build(dispatcher));
	}

	private static void build(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("plannedworld")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("holo")
						.then(Commands.literal("show")
								.executes(c -> show(c, 128))
								.then(Commands.argument("radius", IntegerArgumentType.integer(16, 1024))
										.executes(c -> show(c, IntegerArgumentType.getInteger(c, "radius")))))
						.then(Commands.literal("field")
								.then(Commands.argument("name", StringArgumentType.word())
										.suggests((c, b) -> SharedSuggestionProvider.suggest(fieldNames(), b))
										.executes(c -> field(c, 48))
										.then(Commands.argument("radius", IntegerArgumentType.integer(8, 128))
												.executes(c -> field(c, IntegerArgumentType.getInteger(c, "radius"))))))
						.then(Commands.literal("follow")
								.executes(c -> follow(c, 96))
								.then(Commands.literal("off").executes(HoloCommand::followOff))
								.then(Commands.argument("radius", IntegerArgumentType.integer(16, 256))
										.executes(c -> follow(c, IntegerArgumentType.getInteger(c, "radius")))))
						.then(Commands.literal("clear").executes(HoloCommand::clear))));
	}

	private static List<String> fieldNames() {
		return PlanProvider.registry().fields().stream().map(f -> f.id().name()).toList();
	}

	private static PlanProvider.Entry plan(CommandSourceStack src) {
		if (src.getLevel().getChunkSource().getGenerator() instanceof PlannedChunkGenerator g && g.plan() != null) {
			return g.plan();
		}
		src.sendFailure(Component.literal("This dimension does not use the planned world generator."));
		return null;
	}

	private static HoloModel.Ground ground(PlanProvider.Entry e) {
		return (x, z) -> {
			Column c = e.sampler().column((int) Math.floor(x), (int) Math.floor(z));
			return Math.max(c.top() + 1, c.water());
		};
	}

	/** Resolution of the plan, read once per plan and kept (the file is small, but follow mode asks often). */
	private static synchronized BakedPlan.Resolution resolution(PlanProvider.Entry e) {
		if (cachedEntry != e || cachedResolution == null) {
			cachedResolution = null;
			Optional<BakedPlan.Resolution> res = e.plan().resolved(PlanProvider.registry());
			if (res.isEmpty()) {
				return null;
			}
			cachedResolution = res.get();
			cachedEntry = e;
		}
		return cachedResolution;
	}

	/** Outcome of building the feature view: a text for the player and whether it worked. */
	private record Built(boolean ok, String text, int features) {
	}

	private static Built buildFeatures(ServerLevel level, PlanProvider.Entry e, double x, double z, int radius, String layer) {
		BakedPlan.Resolution res;
		try {
			res = resolution(e);
		} catch (RuntimeException ex) {
			return new Built(false, "The stored resolution is not readable: " + ex.getMessage(), 0);
		}
		if (res == null) {
			return new Built(false, "This plan was baked before the resolution was stored. Stop the server, delete the folder "
					+ e.plan().dir() + " (the document is kept in plan.txt) and start again to bake it anew.", 0);
		}
		HoloModel.Result r = HoloModel.features(res.plan(), res.messages(), x, z, radius, ground(e), MAX_PRIMS);
		HoloSpawner.Shown shown = HoloSpawner.show(level, layer, r.prims());
		String text = r.features() + " features, " + r.plots() + " plots within " + radius + " blocks, " + shown.spawned() + " display entities."
				+ skippedNote(shown)
				+ (r.truncated() ? " Truncated at " + MAX_PRIMS + " shapes, use a smaller radius." : "");
		return new Built(true, text, r.features());
	}

	private static final String LEGEND = " Green = active, yellow = warning, red = not generated, cyan = plot, white = shape.";

	private static int show(CommandContext<CommandSourceStack> c, int radius) {
		CommandSourceStack src = c.getSource();
		PlanProvider.Entry e = plan(src);
		if (e == null) {
			return 0;
		}
		Vec3 pos = src.getPosition();
		Built b = buildFeatures(src.getLevel(), e, pos.x, pos.z, radius, LAYER_FEATURES);
		if (!b.ok()) {
			src.sendFailure(Component.literal(b.text()));
			return 0;
		}
		src.sendSuccess(() -> Component.literal(b.text() + LEGEND), false);
		return b.features();
	}

	private static int follow(CommandContext<CommandSourceStack> c, int radius) {
		CommandSourceStack src = c.getSource();
		ServerPlayer player = src.getPlayer();
		if (player == null) {
			src.sendFailure(Component.literal("Only a player can follow. From the console use 'show' with 'execute positioned'."));
			return 0;
		}
		PlanProvider.Entry e = plan(src);
		if (e == null) {
			return 0;
		}
		Built b = buildFeatures(player.level(), e, player.getX(), player.getZ(), radius, followLayer(player.getUUID()));
		if (!b.ok()) {
			src.sendFailure(Component.literal(b.text()));
			return 0;
		}
		FOLLOWS.put(player.getUUID(), new Follow(radius, player.level(), player.getX(), player.getZ()));
		src.sendSuccess(() -> Component.literal("Following with radius " + radius + ", renewed after every " + (int) FOLLOW_STEP + " blocks you move. "
				+ b.text() + LEGEND + " Stop with /plannedworld holo follow off."), false);
		return b.features();
	}

	private static int followOff(CommandContext<CommandSourceStack> c) {
		ServerPlayer player = c.getSource().getPlayer();
		if (player == null || FOLLOWS.remove(player.getUUID()) == null) {
			c.getSource().sendFailure(Component.literal("You are not following."));
			return 0;
		}
		HoloSpawner.clear(followLayer(player.getUUID()));
		c.getSource().sendSuccess(() -> Component.literal("Stopped following."), false);
		return 1;
	}

	private static String followLayer(UUID player) {
		return "follow:" + player;
	}

	/** Once per second: renew the views of the players who moved, drop the ones of players who left or changed the dimension. */
	private static void tickFollows(net.minecraft.server.MinecraftServer server) {
		if (FOLLOWS.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		for (Map.Entry<UUID, Follow> en : new java.util.ArrayList<>(FOLLOWS.entrySet())) {
			UUID id = en.getKey();
			Follow f = en.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				FOLLOWS.remove(id);
				HoloSpawner.clear(followLayer(id));
				continue;
			}
			boolean sameLevel = player.level() == f.level();
			if (sameLevel && Math.hypot(player.getX() - f.x(), player.getZ() - f.z()) < FOLLOW_STEP) {
				continue;
			}
			if (!sameLevel) {
				HoloSpawner.clear(followLayer(id));
			}
			PlanProvider.Entry e = player.level().getChunkSource().getGenerator() instanceof PlannedChunkGenerator g ? g.plan() : null;
			if (e == null) {
				FOLLOWS.put(id, new Follow(f.radius(), player.level(), player.getX(), player.getZ()));
				continue; // this dimension has no plan: wait until the player is back
			}
			Built b = buildFeatures(player.level(), e, player.getX(), player.getZ(), f.radius(), followLayer(id));
			if (!b.ok()) {
				FOLLOWS.remove(id);
				player.sendSystemMessage(Component.literal("Hologram follow stopped: " + b.text()));
				continue;
			}
			FOLLOWS.put(id, new Follow(f.radius(), player.level(), player.getX(), player.getZ()));
		}
	}

	private static int field(CommandContext<CommandSourceStack> c, int radius) {
		CommandSourceStack src = c.getSource();
		PlanProvider.Entry e = plan(src);
		if (e == null) {
			return 0;
		}
		String name = StringArgumentType.getString(c, "name");
		FieldDef def = PlanProvider.registry().fields().stream()
				.filter(f -> f.id().name().equals(name) || f.id().toString().equals(name)).findFirst().orElse(null);
		if (def == null) {
			src.sendFailure(Component.literal("Unknown field '" + name + "'. Known: " + String.join(", ", fieldNames())));
			return 0;
		}
		int step = Math.max(1, (int) Math.ceil(2.0 * radius / 40));
		Vec3 pos = src.getPosition();
		int x0 = (int) Math.floor(pos.x / step) * step - (radius / step) * step;
		int z0 = (int) Math.floor(pos.z / step) * step - (radius / step) * step;
		int n = 2 * (radius / step) + 1;
		double[][] values = new double[n][n];
		double min = Double.POSITIVE_INFINITY;
		double max = Double.NEGATIVE_INFINITY;
		Id id = def.id();
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				double x = x0 + i * step + 0.5;
				double z = z0 + j * step + 0.5;
				double v = e.plan().nearest(id, x, z);
				// Sparse fields hold their default where nothing was written: leave these cells free
				if (def.sparse() && v == def.defaultValue()) {
					v = Double.NaN;
				} else {
					min = Math.min(min, v);
					max = Math.max(max, v);
				}
				values[i][j] = v;
			}
		}
		// Fields with a known range use it, so that the same color always means the same value. For the others the
		// colors are stretched over the values of this area, which the message says.
		boolean fixed = FIXED_RANGE.contains(id.name());
		double lo = fixed ? 0 : min;
		double hi = fixed ? 1 : max;
		List<HoloModel.Prim> tiles = HoloModel.tiles(x0 + 0.5, z0 + 0.5, step, values, ground(e), lo, hi);
		HoloSpawner.Shown shown = HoloSpawner.show(src.getLevel(), LAYER_FIELD, tiles);
		String text = tiles.isEmpty() ? "Field " + id + " has no data in this area."
				: String.format(java.util.Locale.ROOT, "Field %s: %d tiles of %d blocks, blue = %.3f ... red = %.3f (%s). Values in this area: %.3f to %.3f.",
						id, shown.spawned(), step, lo, hi, fixed ? "fixed scale" : "stretched over this area, colors are not comparable between calls", min, max)
						+ skippedNote(shown);
		src.sendSuccess(() -> Component.literal(text), false);
		return shown.spawned();
	}

	private static String skippedNote(HoloSpawner.Shown shown) {
		return shown.skipped() == 0 ? "" : " " + shown.skipped() + " shapes skipped because their chunks are not loaded (move closer or use forceload).";
	}

	private static int clear(CommandContext<CommandSourceStack> c) {
		FOLLOWS.clear();
		int n = HoloSpawner.clearAll(c.getSource().getServer());
		c.getSource().sendSuccess(() -> Component.literal("Removed " + n + " hologram entities."), false);
		return n;
	}
}
