package io.github.sirgodless.plannedworld.map;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Packets between the mod on the server and the optional mod on the client (plan map). The server only sends them
 * to players whose client announced the channel, so vanilla clients are never addressed. The content of the
 * packets (feature blocks, tiles) is built and tested in {@code core}; here only the framing is defined.
 */
public final class MapPayloads {

	/** Upper bound of a feature block, well below the limit of a clientbound custom payload. */
	public static final int MAX_BLOCK_BYTES = 400_000;

	private MapPayloads() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
		return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, name));
	}

	/** Client to server: the map is opened; {@code knownChecksum} is the plan whose features the client already holds. */
	public record MapRequest(String knownChecksum) implements CustomPacketPayload {
		public static final Type<MapRequest> TYPE = typeOf("map_request");
		public static final StreamCodec<RegistryFriendlyByteBuf, MapRequest> CODEC = CustomPacketPayload.codec(MapRequest::write, MapRequest::new);

		MapRequest(RegistryFriendlyByteBuf b) {
			this(b.readUtf(128));
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeUtf(knownChecksum, 128);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** State of the answer to a {@link MapRequest}. */
	public enum Status { OK, UNCHANGED, DENIED, NO_PLAN, NO_RESOLUTION }

	/**
	 * Server to client: answer to the request. With {@code OK}, {@code blocks} {@link FeatureBlock} packets follow;
	 * with {@code UNCHANGED} the client keeps its features.
	 */
	public record MapInfo(Status status, long worldSize, int seaLevel, String checksum, int blocks) implements CustomPacketPayload {
		public static final Type<MapInfo> TYPE = typeOf("map_info");
		public static final StreamCodec<RegistryFriendlyByteBuf, MapInfo> CODEC = CustomPacketPayload.codec(MapInfo::write, MapInfo::new);

		MapInfo(RegistryFriendlyByteBuf b) {
			this(b.readEnum(Status.class), b.readVarLong(), b.readVarInt(), b.readUtf(128), b.readVarInt());
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeEnum(status);
			b.writeVarLong(worldSize);
			b.writeVarInt(seaLevel);
			b.writeUtf(checksum, 128);
			b.writeVarInt(blocks);
		}

		public static MapInfo of(Status status) {
			return new MapInfo(status, 0, 0, "", 0);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to client: a block of features (format: {@code MapFeatures.encode}). */
	public record FeatureBlock(String checksum, int index, byte[] data) implements CustomPacketPayload {
		public static final Type<FeatureBlock> TYPE = typeOf("feature_block");
		public static final StreamCodec<RegistryFriendlyByteBuf, FeatureBlock> CODEC = CustomPacketPayload.codec(FeatureBlock::write, FeatureBlock::new);

		FeatureBlock(RegistryFriendlyByteBuf b) {
			this(b.readUtf(128), b.readVarInt(), b.readByteArray(MAX_BLOCK_BYTES + 1024));
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeUtf(checksum, 128);
			b.writeVarInt(index);
			b.writeByteArray(data);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client to server: asks for one terrain tile (see {@code PlanRaster}). */
	public record TileRequest(int level, int tx, int tz) implements CustomPacketPayload {
		public static final Type<TileRequest> TYPE = typeOf("tile_request");
		public static final StreamCodec<RegistryFriendlyByteBuf, TileRequest> CODEC = CustomPacketPayload.codec(TileRequest::write, TileRequest::new);

		TileRequest(RegistryFriendlyByteBuf b) {
			this(b.readVarInt(), b.readVarInt(), b.readVarInt());
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeVarInt(level);
			b.writeVarInt(tx);
			b.writeVarInt(tz);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to client: one terrain tile, {@code TILE * TILE} bytes surface and as many bytes shade. */
	public record TileData(int level, int tx, int tz, byte[] surface, byte[] shade) implements CustomPacketPayload {
		public static final Type<TileData> TYPE = typeOf("tile_data");
		public static final StreamCodec<RegistryFriendlyByteBuf, TileData> CODEC = CustomPacketPayload.codec(TileData::write, TileData::new);

		TileData(RegistryFriendlyByteBuf b) {
			this(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readByteArray(1 << 16), b.readByteArray(1 << 16));
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeVarInt(level);
			b.writeVarInt(tx);
			b.writeVarInt(tz);
			b.writeByteArray(surface);
			b.writeByteArray(shade);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client to server: teleport to a block column. The server uses {@code /tp}, so its permission rules apply. */
	public record TeleportRequest(int x, int z) implements CustomPacketPayload {
		public static final Type<TeleportRequest> TYPE = typeOf("teleport_request");
		public static final StreamCodec<RegistryFriendlyByteBuf, TeleportRequest> CODEC = CustomPacketPayload.codec(TeleportRequest::write, TeleportRequest::new);

		TeleportRequest(RegistryFriendlyByteBuf b) {
			this(b.readInt(), b.readInt());
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeInt(x);
			b.writeInt(z);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Registers all types, on server and client alike (called from the common entry point). */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(MapRequest.TYPE, MapRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TileRequest.TYPE, TileRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TeleportRequest.TYPE, TeleportRequest.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MapInfo.TYPE, MapInfo.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FeatureBlock.TYPE, FeatureBlock.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TileData.TYPE, TileData.CODEC);
	}
}
