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
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /plannedworld holo ...}: shows what the plan contains as hologram in the world. Debug tool for
 * server operators (permission level gamemaster); changes nothing in the world or the plan.
 *
 * <ul>
 * <li>{@code show [radius]}: bounds, shape and plots of all features around the position, with label and status.
 * <li>{@code field <name> [radius]}: flat colored tiles of a field (blue = low, red = high).
 * <li>{@code clear}: removes everything again.
 * </ul>
 */
public final class HoloCommand {

	static final String LAYER_FEATURES = "features";
	static final String LAYER_FIELD = "field";
	private static final int MAX_PRIMS = 3500;

	private HoloCommand() {
	}

	public static void register() {
		HoloSpawner.register();
		ServerLifecycleEvents.SERVER_STOPPING.register(HoloSpawner::clearAll);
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

	private static int show(CommandContext<CommandSourceStack> c, int radius) {
		CommandSourceStack src = c.getSource();
		PlanProvider.Entry e = plan(src);
		if (e == null) {
			return 0;
		}
		ExtensionRegistry reg = PlanProvider.registry();
		Optional<BakedPlan.Resolution> res;
		try {
			res = e.plan().resolved(reg);
		} catch (RuntimeException ex) {
			src.sendFailure(Component.literal("The stored resolution is not readable: " + ex.getMessage()));
			return 0;
		}
		if (res.isEmpty()) {
			src.sendFailure(Component.literal("This plan was baked before the resolution was stored. Stop the server, delete the folder "
					+ e.plan().dir() + " (the document is kept in plan.txt) and start again to bake it anew."));
			return 0;
		}
		Vec3 pos = src.getPosition();
		HoloModel.Result r = HoloModel.features(res.get().plan(), res.get().messages(), pos.x, pos.z, radius, ground(e), MAX_PRIMS);
		HoloSpawner.Shown shown = HoloSpawner.show(src.getLevel(), LAYER_FEATURES, r.prims());
		String text = r.features() + " features, " + r.plots() + " plots within " + radius + " blocks, " + shown.spawned() + " display entities."
				+ skippedNote(shown)
				+ (r.truncated() ? " Truncated at " + MAX_PRIMS + " shapes, use a smaller radius." : "")
				+ " Green = active, yellow = warning, red = not generated, cyan = plot, white = shape.";
		src.sendSuccess(() -> Component.literal(text), false);
		return r.features();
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
		List<HoloModel.Prim> tiles = HoloModel.tiles(x0 + 0.5, z0 + 0.5, step, values, ground(e));
		HoloSpawner.Shown shown = HoloSpawner.show(src.getLevel(), LAYER_FIELD, tiles);
		String text = tiles.isEmpty() ? "Field " + id + " has no data in this area."
				: String.format(java.util.Locale.ROOT, "Field %s: %d tiles of %d blocks, blue = %.3f ... red = %.3f.", id, shown.spawned(), step, min, max)
						+ skippedNote(shown);
		src.sendSuccess(() -> Component.literal(text), false);
		return shown.spawned();
	}

	private static String skippedNote(HoloSpawner.Shown shown) {
		return shown.skipped() == 0 ? "" : " " + shown.skipped() + " shapes skipped because their chunks are not loaded (move closer or use forceload).";
	}

	private static int clear(CommandContext<CommandSourceStack> c) {
		int n = HoloSpawner.clearAll(c.getSource().getServer());
		c.getSource().sendSuccess(() -> Component.literal("Removed " + n + " hologram entities."), false);
		return n;
	}
}
