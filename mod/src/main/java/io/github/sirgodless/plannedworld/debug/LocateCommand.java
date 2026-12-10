package io.github.sirgodless.plannedworld.debug;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.sirgodless.plannedworld.api.Message;
import io.github.sirgodless.plannedworld.api.math.GeometryMath;
import io.github.sirgodless.plannedworld.api.model.ResolvedFeature;
import io.github.sirgodless.plannedworld.core.bake.BakedPlan;
import io.github.sirgodless.plannedworld.core.terrain.Column;
import io.github.sirgodless.plannedworld.worldgen.PlanProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /plannedworld locate <what>}: finds the nearest feature of the plan, like {@code /locate} for structures.
 * {@code what} is a type ({@code village} or {@code plannedworld:village}) or the ID of one feature. Only features that
 * exist (status active) count; the coordinates in the answer are clickable and suggest a teleport.
 */
public final class LocateCommand {

	private LocateCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> build(dispatcher));
	}

	private static void build(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("plannedworld")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("locate")
						.then(Commands.argument("what", StringArgumentType.greedyString())
								.suggests((c, b) -> SharedSuggestionProvider.suggest(names(c.getSource()), b))
								.executes(LocateCommand::locate))));
	}

	/** Suggestions: the type names that occur in the plan. */
	private static List<String> names(CommandSourceStack src) {
		TreeSet<String> out = new TreeSet<>();
		try {
			if (src.getLevel().getChunkSource().getGenerator() instanceof io.github.sirgodless.plannedworld.worldgen.PlannedChunkGenerator g && g.plan() != null) {
				BakedPlan.Resolution res = HoloCommand.resolution(g.plan());
				if (res != null) {
					for (ResolvedFeature r : res.plan().all()) {
						out.add(r.placed().feature().type().name());
					}
				}
			}
		} catch (RuntimeException ignored) {
			// no suggestions
		}
		return new ArrayList<>(out);
	}

	private record Hit(ResolvedFeature feature, double x, double z, double distance) {
	}

	private static int locate(CommandContext<CommandSourceStack> c) {
		CommandSourceStack src = c.getSource();
		PlanProvider.Entry e = HoloCommand.plan(src);
		if (e == null) {
			return 0;
		}
		String what = StringArgumentType.getString(c, "what").strip();
		BakedPlan.Resolution res;
		try {
			res = HoloCommand.resolution(e);
		} catch (RuntimeException ex) {
			src.sendFailure(Component.literal("The stored resolution is not readable: " + ex.getMessage()));
			return 0;
		}
		if (res == null) {
			src.sendFailure(Component.literal("This plan was baked before the resolution was stored. Stop the server, delete the folder "
					+ e.plan().dir() + " (the document is kept in plan.txt) and start again to bake it anew."));
			return 0;
		}
		Vec3 pos = src.getPosition();
		Hit best = null;
		int total = 0;
		int active = 0;
		ResolvedFeature nearestMissing = null;
		for (ResolvedFeature r : res.plan().all()) {
			var f = r.placed().feature();
			if (!(f.id().equals(what) || f.type().toString().equals(what) || f.type().name().equals(what))) {
				continue;
			}
			total++;
			if (!r.active()) {
				if (nearestMissing == null) {
					nearestMissing = r;
				}
				continue;
			}
			active++;
			Hit h = nearest(r, pos.x, pos.z);
			if (best == null || h.distance() < best.distance()) {
				best = h;
			}
		}
		if (best == null) {
			if (total == 0) {
				src.sendFailure(Component.literal("No feature or type '" + what + "' in the plan. Suggestions: " + String.join(", ", names(src))));
			} else {
				String reason = reasonOf(res.messages(), nearestMissing.placed().feature().id());
				src.sendFailure(Component.literal(total + " feature(s) '" + what + "' in the plan, none is generated (for example "
						+ nearestMissing.placed().feature().id() + reason + ")."));
			}
			return 0;
		}
		int tx = (int) Math.round(best.x());
		int tz = (int) Math.round(best.z());
		Column col = e.sampler().column(tx, tz);
		int ty = Math.max(col.top(), col.water()) + 2;
		String command = "/tp @s " + tx + " " + ty + " " + tz;
		MutableComponent coords = ComponentUtils.wrapInSquareBrackets(Component.literal(tx + ", " + tz))
				.withStyle(s -> s.withColor(0x55FF55).withClickEvent(new ClickEvent.RunCommand(command)));
		var f = best.feature().placed().feature();
		int distance = (int) Math.round(best.distance());
		int count = active;
		int all = total;
		MutableComponent text = Component.literal("Nearest " + f.type() + " '" + f.id() + "' at ").append(coords)
				.append(Component.literal(", " + distance + " blocks away" + (all > 1 ? " (" + count + " of " + all + " exist)" : "") + "."));
		src.sendSuccess(() -> text, false);
		return distance;
	}

	/** Nearest point of the feature to the position: the anchor of a point, the nearest spot on the line or the border of a shape. */
	private static Hit nearest(ResolvedFeature r, double px, double pz) {
		double bx = r.placed().geometry().anchorX();
		double bz = r.placed().geometry().anchorZ();
		double best = Double.MAX_VALUE;
		for (GeometryMath.Segment s : GeometryMath.segments(r.placed().geometry())) {
			GeometryMath.Nearest n = GeometryMath.nearestOnSegment(px, pz, s.ax(), s.az(), s.bx(), s.bz());
			if (n.distance() < best) {
				best = n.distance();
				bx = s.ax() + n.t() * (s.bx() - s.ax());
				bz = s.az() + n.t() * (s.bz() - s.az());
			}
		}
		return new Hit(r, bx, bz, best == Double.MAX_VALUE ? Math.hypot(bx - px, bz - pz) : best);
	}

	private static String reasonOf(List<Message> messages, String featureId) {
		for (Message m : messages) {
			if (m.featureId().equals(featureId)) {
				return ": " + m.text().key();
			}
		}
		return "";
	}
}
