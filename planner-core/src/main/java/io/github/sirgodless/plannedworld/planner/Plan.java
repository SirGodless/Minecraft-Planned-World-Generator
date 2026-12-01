package io.github.sirgodless.plannedworld.planner;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Ergebnis von Stufe A: Raster und Vektoren. Nach dem Erzeugen unveraenderlich und damit von beliebig vielen Threads lesbar.
 *
 * <p>Alle Koordinaten der Vektoren sind Blockkoordinaten, der Ursprung ist die Nordwestecke der Welt (0 bis {@code worldSizeBlocks}).
 */
public final class Plan {

	/** Zelle ist Meer. */
	public static final int FLAG_OCEAN = 1;
	/** Zelle gehoert zu einem See. */
	public static final int FLAG_LAKE = 2;
	/** Zelle liegt an einem Fluss. */
	public static final int FLAG_RIVER = 4;

	/** Ein Fluss als Linie mit Breite. Punkte laufen flussabwaerts. */
	public record River(int id, double[] x, double[] z, float[] width, float[] waterLevel) {
	}

	/** Ein See: flache Wasserflaeche auf einer Hoehe. */
	public record Lake(int id, float waterLevel, int cells, double centerX, double centerZ) {
	}

	/** Ein Siedlungsplatz. {@code size} ist die Wichtigkeit (1 bis 3). */
	public record Settlement(int id, double x, double z, float groundHeight, float score, int size, String type) {
	}

	public enum RoadClass { MAIN, SECONDARY }

	/** Eine Strasse als Linie, von Siedlung {@code from} nach Siedlung {@code to}. */
	public record Road(int id, int from, int to, RoadClass roadClass, double[] x, double[] z, float width) {
	}

	public enum CrossingType { FORD, SIMPLE_BRIDGE, ARCH_BRIDGE }

	/** Eine Querung: wo eine Strasse einen Fluss kreuzt. Die Bruecke wird spaeter blockgenau gebaut (Phase 4). */
	public record Crossing(int id, int roadId, double x, double z, double dirX, double dirZ, double span, float deckHeight, CrossingType type) {
	}

	private final PlanConfig config;
	private final int n;
	private final float[] height;
	private final float[] waterLevel;
	private final byte[] biome;
	private final byte[] flags;
	private final float[] flow;
	private final List<String> biomeIds;
	private final List<River> rivers;
	private final List<Lake> lakes;
	private final List<Settlement> settlements;
	private final List<Road> roads;
	private final List<Crossing> crossings;

	Plan(PlanConfig config, float[] height, float[] waterLevel, byte[] biome, byte[] flags, float[] flow, List<String> biomeIds,
			List<River> rivers, List<Lake> lakes, List<Settlement> settlements, List<Road> roads, List<Crossing> crossings) {
		this.config = config;
		this.n = config.gridSize();
		this.height = height;
		this.waterLevel = waterLevel;
		this.biome = biome;
		this.flags = flags;
		this.flow = flow;
		this.biomeIds = List.copyOf(biomeIds);
		this.rivers = List.copyOf(rivers);
		this.lakes = List.copyOf(lakes);
		this.settlements = List.copyOf(settlements);
		this.roads = List.copyOf(roads);
		this.crossings = List.copyOf(crossings);
	}

	public PlanConfig config() {
		return config;
	}

	public int gridSize() {
		return n;
	}

	public double cellSizeBlocks() {
		return config.cellSizeBlocks();
	}

	public List<String> biomeIds() {
		return biomeIds;
	}

	public List<River> rivers() {
		return rivers;
	}

	public List<Lake> lakes() {
		return lakes;
	}

	public List<Settlement> settlements() {
		return settlements;
	}

	public List<Road> roads() {
		return roads;
	}

	public List<Crossing> crossings() {
		return crossings;
	}

	private int cellOf(double block) {
		int c = (int) Math.floor(block / config.cellSizeBlocks());
		return Math.min(Math.max(c, 0), n - 1);
	}

	/** Zielhoehe der Zelle (Y), ohne Flussbetten. */
	public float heightCell(int cx, int cz) {
		return height[cz * n + cx];
	}

	/** Zielhoehe an einer Blockposition, bilinear zwischen den Zellmitten. */
	public float heightAt(double blockX, double blockZ) {
		double cs = config.cellSizeBlocks();
		double fx = blockX / cs - 0.5;
		double fz = blockZ / cs - 0.5;
		int x0 = (int) Math.floor(fx);
		int z0 = (int) Math.floor(fz);
		float tx = (float) (fx - x0);
		float tz = (float) (fz - z0);
		float h00 = height[clamp(z0) * n + clamp(x0)];
		float h10 = height[clamp(z0) * n + clamp(x0 + 1)];
		float h01 = height[clamp(z0 + 1) * n + clamp(x0)];
		float h11 = height[clamp(z0 + 1) * n + clamp(x0 + 1)];
		float top = h00 + (h10 - h00) * tx;
		float bottom = h01 + (h11 - h01) * tx;
		return top + (bottom - top) * tz;
	}

	private int clamp(int c) {
		return Math.min(Math.max(c, 0), n - 1);
	}

	/** Biom-ID an einer Blockposition. */
	public String biomeAt(double blockX, double blockZ) {
		return biomeIds.get(biome[cellOf(blockZ) * n + cellOf(blockX)] & 0xFF);
	}

	public int biomeIndexCell(int cx, int cz) {
		return biome[cz * n + cx] & 0xFF;
	}

	public int flagsCell(int cx, int cz) {
		return flags[cz * n + cx];
	}

	/** Wasserhoehe der Zelle (Meer oder See), sonst NaN. Fluesse sind Vektoren. */
	public float waterLevelCell(int cx, int cz) {
		return waterLevel[cz * n + cx];
	}

	/** Einzugsgebiet der Zelle in Bloecken zum Quadrat, gewichtet mit dem Niederschlag. */
	public float flowCell(int cx, int cz) {
		return flow[cz * n + cx];
	}

	public boolean isOceanAt(double blockX, double blockZ) {
		return (flags[cellOf(blockZ) * n + cellOf(blockX)] & FLAG_OCEAN) != 0;
	}

	/** Kennzahlen als Text, zum Beispiel fuer die Kommandozeile. */
	public String stats() {
		long ocean = 0;
		long lake = 0;
		long river = 0;
		for (byte f : flags) {
			if ((f & FLAG_OCEAN) != 0) {
				ocean++;
			}
			if ((f & FLAG_LAKE) != 0) {
				lake++;
			}
			if ((f & FLAG_RIVER) != 0) {
				river++;
			}
		}
		double total = (double) flags.length;
		double riverKm = 0;
		for (River r : rivers) {
			for (int i = 0; i + 1 < r.x().length; i++) {
				riverKm += Math.hypot(r.x()[i + 1] - r.x()[i], r.z()[i + 1] - r.z()[i]);
			}
		}
		double roadKm = 0;
		for (Road r : roads) {
			for (int i = 0; i + 1 < r.x().length; i++) {
				roadKm += Math.hypot(r.x()[i + 1] - r.x()[i], r.z()[i + 1] - r.z()[i]);
			}
		}
		double sinSum = 0;
		int sinCount = 0;
		int straight = 0;
		for (Road r : roads) {
			int last = r.x().length - 1;
			double chord = Math.hypot(r.x()[last] - r.x()[0], r.z()[last] - r.z()[0]);
			if (chord < 12 * cellSizeBlocks()) {
				continue;
			}
			double len = 0;
			double maxDev = 0;
			for (int i = 0; i < last; i++) {
				len += Math.hypot(r.x()[i + 1] - r.x()[i], r.z()[i + 1] - r.z()[i]);
			}
			double dx = r.x()[last] - r.x()[0];
			double dz = r.z()[last] - r.z()[0];
			for (int i = 0; i <= last; i++) {
				maxDev = Math.max(maxDev, Math.abs((r.x()[i] - r.x()[0]) * dz - (r.z()[i] - r.z()[0]) * dx) / chord);
			}
			sinSum += len / chord;
			sinCount++;
			if (maxDev < 0.02 * chord) {
				straight++;
			}
		}
		int ford = 0;
		int simple = 0;
		int arch = 0;
		for (Crossing c : crossings) {
			switch (c.type()) {
				case FORD -> ford++;
				case SIMPLE_BRIDGE -> simple++;
				case ARCH_BRIDGE -> arch++;
			}
		}
		return String.format("Meer %.1f %%, Seen %.2f %% (%d), Flusszellen %d (%d Fluesse, %.1f km), Siedlungen %d, Strassen %d (%.1f km, mittlere Kruemmung %.3f, fast gerade: %d), Querungen %d (Furt %d, Bruecke %d, Bogen %d)",
				100 * ocean / total, 100 * lake / total, lakes.size(), river, rivers.size(), riverKm / 1000, settlements.size(), roads.size(), roadKm / 1000, sinCount == 0 ? 1.0 : sinSum / sinCount, straight,
				crossings.size(), ford, simple, arch);
	}

	/**
	 * Pruefsumme des gesamten Plans (SHA-256, hex). Zwei Plaene mit gleicher Pruefsumme sind gleich.
	 * Sie geht ueber Raster und Vektoren in einer festen Reihenfolge.
	 */
	public String checksum() {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			ByteBuffer cfg = ByteBuffer.allocate(8 + 4 + 4 + 8);
			cfg.putLong(config.seed()).putInt(config.worldSizeBlocks()).putInt(config.gridSize()).putDouble(config.terrainScale());
			md.update(cfg.array());
			update(md, height);
			update(md, waterLevel);
			update(md, flow);
			md.update(biome);
			md.update(flags);
			for (String id : biomeIds) {
				md.update(id.getBytes(StandardCharsets.UTF_8));
				md.update((byte) 0);
			}
			for (River r : rivers) {
				md.update(ByteBuffer.allocate(4).putInt(r.id()).array());
				update(md, r.x());
				update(md, r.z());
				update(md, r.width());
				update(md, r.waterLevel());
			}
			for (Lake l : lakes) {
				md.update(ByteBuffer.allocate(4 + 4 + 4 + 8 + 8).putInt(l.id()).putFloat(l.waterLevel()).putInt(l.cells()).putDouble(l.centerX()).putDouble(l.centerZ()).array());
			}
			for (Settlement s : settlements) {
				md.update(ByteBuffer.allocate(4 + 8 + 8 + 4 + 4 + 4).putInt(s.id()).putDouble(s.x()).putDouble(s.z()).putFloat(s.groundHeight()).putFloat(s.score()).putInt(s.size()).array());
				md.update(s.type().getBytes(StandardCharsets.UTF_8));
			}
			for (Road r : roads) {
				md.update(ByteBuffer.allocate(4 * 4 + 4).putInt(r.id()).putInt(r.from()).putInt(r.to()).putInt(r.roadClass().ordinal()).putFloat(r.width()).array());
				update(md, r.x());
				update(md, r.z());
			}
			for (Crossing c : crossings) {
				md.update(ByteBuffer.allocate(4 + 4 + 8 * 5 + 4 + 4).putInt(c.id()).putInt(c.roadId()).putDouble(c.x()).putDouble(c.z()).putDouble(c.dirX())
						.putDouble(c.dirZ()).putDouble(c.span()).putFloat(c.deckHeight()).putInt(c.type().ordinal()).array());
			}
			return HexFormat.of().formatHex(md.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void update(MessageDigest md, float[] a) {
		ByteBuffer b = ByteBuffer.allocate(Math.min(a.length, 8192) * 4);
		for (int i = 0; i < a.length; ) {
			b.clear();
			int end = Math.min(a.length, i + 8192);
			for (; i < end; i++) {
				b.putFloat(a[i]);
			}
			md.update(b.array(), 0, b.position());
		}
	}

	private static void update(MessageDigest md, double[] a) {
		ByteBuffer b = ByteBuffer.allocate(Math.max(8, Math.min(a.length, 4096) * 8));
		for (int i = 0; i < a.length; ) {
			b.clear();
			int end = Math.min(a.length, i + 4096);
			for (; i < end; i++) {
				b.putDouble(a[i]);
			}
			md.update(b.array(), 0, b.position());
		}
	}
}
