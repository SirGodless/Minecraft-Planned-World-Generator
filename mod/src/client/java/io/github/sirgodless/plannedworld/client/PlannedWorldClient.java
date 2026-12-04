package io.github.sirgodless.plannedworld.client;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.map.MapPayloads.FeatureBlock;
import io.github.sirgodless.plannedworld.map.MapPayloads.MapInfo;
import io.github.sirgodless.plannedworld.map.MapPayloads.TileData;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Client entry point of the optional client part: the plan map on the key {@code M}. Nothing here is needed to join
 * a world with the mod; without it the server and the world work as before.
 */
public final class PlannedWorldClient implements ClientModInitializer {

	private static KeyMapping openMap;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "main"));
		openMap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.plannedworld.map", InputConstants.KEY_M, category));

		ClientPlayNetworking.registerGlobalReceiver(MapInfo.TYPE, (payload, ctx) -> MapClient.onInfo(payload));
		ClientPlayNetworking.registerGlobalReceiver(FeatureBlock.TYPE, (payload, ctx) -> MapClient.onBlock(payload));
		ClientPlayNetworking.registerGlobalReceiver(TileData.TYPE, (payload, ctx) -> MapClient.onTile(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MapClient.reset());
		ClientTickEvents.END_CLIENT_TICK.register(PlannedWorldClient::tick);
	}

	static KeyMapping openMapKey() {
		return openMap;
	}

	private static void tick(Minecraft mc) {
		while (openMap.consumeClick()) {
			if (mc.player == null || mc.gui.screen() != null) {
				continue;
			}
			if (!MapClient.serverHasMod()) {
				mc.player.sendSystemMessage(Component.translatable("plannedworld.map.no_server_mod"));
				continue;
			}
			mc.gui.setScreen(new PlanMapScreen());
		}
	}
}
