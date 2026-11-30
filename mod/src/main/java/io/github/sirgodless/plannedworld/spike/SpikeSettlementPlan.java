package io.github.sirgodless.plannedworld.spike;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.level.block.Rotation;

/**
 * SPIKE 4: Testplan mit Siedlungsknoten (feste Blockpositionen) und der Ausrichtung, die der Plan pro Knoten vorgibt
 * (steht stellvertretend fuer die Richtung der naechsten Strasse).
 */
public final class SpikeSettlementPlan {

	public record Node(int x, int z, Rotation rotation) {
		public int chunkX() {
			return Math.floorDiv(x, 16);
		}

		public int chunkZ() {
			return Math.floorDiv(z, 16);
		}
	}

	private static final Rotation[] ROTATIONS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};

	/** Im Spike vom Selbsttest gesetzt, bevor die betroffenen Chunks erzeugt werden. */
	private static volatile List<Node> NODES = List.of();

	private SpikeSettlementPlan() {
	}

	/** Setzt die Knoten anhand von Positionen. Die Ausrichtung wechselt reihum. */
	public static void setNodes(List<int[]> positions) {
		Node[] nodes = new Node[positions.size()];
		for (int i = 0; i < nodes.length; i++) {
			nodes[i] = new Node(positions.get(i)[0], positions.get(i)[1], ROTATIONS[i % ROTATIONS.length]);
		}
		NODES = List.of(nodes);
	}

	public static List<Node> nodes() {
		return NODES;
	}

	/** Gibt es in diesem Chunk einen Siedlungsknoten? */
	public static boolean hasNodeInChunk(int chunkX, int chunkZ) {
		return rotationForChunk(chunkX, chunkZ).isPresent();
	}

	/** Ausrichtung des Knotens in diesem Chunk, falls es einen gibt. */
	public static Optional<Rotation> rotationForChunk(int chunkX, int chunkZ) {
		for (Node n : NODES) {
			if (n.chunkX() == chunkX && n.chunkZ() == chunkZ) {
				return Optional.of(n.rotation());
			}
		}
		return Optional.empty();
	}
}
