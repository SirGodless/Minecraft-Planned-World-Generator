package io.github.sirgodless.plannedworld.debug;

import com.mojang.math.Transformation;
import io.github.sirgodless.plannedworld.debug.HoloModel.Hue;
import io.github.sirgodless.plannedworld.debug.HoloModel.Label;
import io.github.sirgodless.plannedworld.debug.HoloModel.Line;
import io.github.sirgodless.plannedworld.debug.HoloModel.Prim;
import io.github.sirgodless.plannedworld.debug.HoloModel.Tile;
import io.github.sirgodless.plannedworld.debug.HoloModel.TextLine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Creates the display entities of the hologram debug view on the server and removes them again. Only
 * vanilla entities are used, so vanilla clients see the view as well (no client code). The entities are tagged
 * ({@link #TAG}); what remains after a crash is removed when its chunk is loaded.
 */
public final class HoloSpawner {

	public static final String TAG = "plannedworld_holo";
	/** Display range factor; the client multiplies it with 64 blocks. */
	private static final float VIEW_RANGE = 8f;
	private static final float LABEL_SCALE = 4f;

	/** Layer name to entities of the view; only used on the server thread. */
	private static final Map<String, List<Entity>> LAYERS = new HashMap<>();
	private static final Set<UUID> LIVE = new HashSet<>();

	private HoloSpawner() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !LIVE.contains(entity.getUUID())) {
				level.getServer().execute(entity::discard);
			}
		});
	}

	/** Result of {@link #show}: created entities, and shapes dropped because their chunk is not loaded. */
	public record Shown(int spawned, int skipped) {
	}

	/** Replaces the entities of a layer with the given shapes. */
	public static Shown show(ServerLevel level, String layer, List<Prim> prims) {
		clear(layer);
		List<Entity> entities = new ArrayList<>(prims.size());
		int skipped = 0;
		for (Prim p : prims) {
			Entity e = switch (p) {
				case Line l -> line(level, l);
				case Label l -> label(level, l);
				case Tile t -> tile(level, t);
			};
			// An entity added to a chunk that is not loaded would be written into the chunk file: only spawn where chunks tick
			LIVE.add(e.getUUID());
			if (level.isPositionEntityTicking(e.blockPosition()) && level.addFreshEntity(e)) {
				entities.add(e);
			} else {
				LIVE.remove(e.getUUID());
				skipped++;
			}
		}
		LAYERS.put(layer, entities);
		return new Shown(entities.size(), skipped);
	}

	public static void clear(String layer) {
		List<Entity> list = LAYERS.remove(layer);
		if (list != null) {
			for (Entity e : list) {
				LIVE.remove(e.getUUID());
				e.discard();
			}
		}
	}

	/** Removes all entities of the view, also the ones found by tag in the loaded chunks. Returns the number removed. */
	public static int clearAll(MinecraftServer server) {
		int n = 0;
		for (List<Entity> list : LAYERS.values()) {
			n += list.size();
		}
		for (String layer : new ArrayList<>(LAYERS.keySet())) {
			clear(layer);
		}
		LIVE.clear();
		for (ServerLevel level : server.getAllLevels()) {
			List<Entity> stray = new ArrayList<>();
			for (Entity e : level.getAllEntities()) {
				if (e.entityTags().contains(TAG)) {
					stray.add(e);
				}
			}
			for (Entity e : stray) {
				e.discard();
				n++;
			}
		}
		return n;
	}

	private static Display.BlockDisplay block(ServerLevel level, Block block, double x, double y, double z, Transformation t) {
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		d.setPos(x, y, z);
		d.setBlockState(block.defaultBlockState());
		d.setTransformation(t);
		d.setBrightnessOverride(Brightness.FULL_BRIGHT);
		d.setViewRange(VIEW_RANGE);
		d.setShadowRadius(0f);
		d.addTag(TAG);
		return d;
	}

	/** Thin bar from the first to the second point: unit cube, scaled along z and turned to the direction. */
	static Display.BlockDisplay line(ServerLevel level, Line l) {
		Vector3f dir = new Vector3f((float) (l.x1() - l.x0()), (float) (l.y1() - l.y0()), (float) (l.z1() - l.z0()));
		float len = dir.length();
		float th = (float) l.thickness();
		Quaternionf rot = new Quaternionf();
		if (len > 1e-4f) {
			rot.rotationTo(new Vector3f(0, 0, 1), dir.normalize(new Vector3f()));
		}
		Vector3f offset = new Vector3f(-th / 2, -th / 2, 0).rotate(rot);
		Transformation t = new Transformation(offset, rot, new Vector3f(th, th, Math.max(len, th)), new Quaternionf());
		return block(level, blockOf(l.hue()), l.x0(), l.y0(), l.z0(), t);
	}

	static Display.BlockDisplay tile(ServerLevel level, Tile t) {
		Block b = switch (t.step()) {
			case 0 -> Blocks.STAINED_GLASS.blue();
			case 1 -> Blocks.STAINED_GLASS.cyan();
			case 2 -> Blocks.STAINED_GLASS.lime();
			case 3 -> Blocks.STAINED_GLASS.yellow();
			case 4 -> Blocks.STAINED_GLASS.orange();
			default -> Blocks.STAINED_GLASS.red();
		};
		float s = (float) t.size();
		return block(level, b, t.x(), t.y(), t.z(), new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(s, 0.15f, s), new Quaternionf()));
	}

	static Display.TextDisplay label(ServerLevel level, Label l) {
		Display.TextDisplay d = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, level);
		d.setPos(l.x(), l.y(), l.z());
		MutableComponent text = Component.empty();
		boolean first = true;
		for (TextLine line : l.lines()) {
			if (!first) {
				text.append("\n");
			}
			first = false;
			text.append(Component.literal(line.text()).withColor(textColor(line.hue())));
		}
		d.setText(text);
		d.setLineWidth(400);
		d.setBackgroundColor(0xA0000000);
		d.setFlags((byte) 2); // visible through blocks
		d.setBillboardConstraints(Display.BillboardConstraints.CENTER);
		d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(LABEL_SCALE, LABEL_SCALE, LABEL_SCALE), new Quaternionf()));
		d.setBrightnessOverride(Brightness.FULL_BRIGHT);
		d.setViewRange(VIEW_RANGE);
		d.addTag(TAG);
		return d;
	}

	private static Block blockOf(Hue hue) {
		return switch (hue) {
			case GREEN -> Blocks.CONCRETE.lime();
			case RED -> Blocks.CONCRETE.red();
			case YELLOW -> Blocks.CONCRETE.yellow();
			case CYAN -> Blocks.CONCRETE.cyan();
			case WHITE -> Blocks.CONCRETE.white();
			case ORANGE -> Blocks.CONCRETE.orange();
		};
	}

	private static int textColor(Hue hue) {
		return switch (hue) {
			case GREEN -> 0x55FF55;
			case RED -> 0xFF5555;
			case YELLOW -> 0xFFFF55;
			case CYAN -> 0x55FFFF;
			case WHITE -> 0xFFFFFF;
			case ORANGE -> 0xFFAA00;
		};
	}
}
