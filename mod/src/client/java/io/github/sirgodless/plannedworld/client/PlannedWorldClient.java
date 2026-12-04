package io.github.sirgodless.plannedworld.client;

import io.github.sirgodless.plannedworld.PlannedWorldMod;
import io.github.sirgodless.plannedworld.map.MapPayloads.FeatureBlock;
import io.github.sirgodless.plannedworld.map.MapPayloads.AroundData;
import io.github.sirgodless.plannedworld.map.MapPayloads.LayerTileData;
import io.github.sirgodless.plannedworld.map.MapPayloads.MapInfo;
import io.github.sirgodless.plannedworld.map.MapPayloads.TileData;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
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
	private static KeyMapping toggleOverlay;
	private static KeyMapping togglePanel;
	private static KeyMapping nextLayer;
	private static KeyMapping previousLayer;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "main"));
		openMap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.plannedworld.map", InputConstants.KEY_M, category));
		toggleOverlay = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.plannedworld.overlay", InputConstants.KEY_O, category));
		togglePanel = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.plannedworld.panel", InputConstants.KEY_J, category));
		nextLayer = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.plannedworld.layer_next", InputConstants.KEY_PERIOD, category));
		previousLayer = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.plannedworld.layer_previous", InputConstants.KEY_COMMA, category));

		ClientPlayNetworking.registerGlobalReceiver(MapInfo.TYPE, (payload, ctx) -> MapClient.onInfo(payload));
		ClientPlayNetworking.registerGlobalReceiver(FeatureBlock.TYPE, (payload, ctx) -> MapClient.onBlock(payload));
		ClientPlayNetworking.registerGlobalReceiver(TileData.TYPE, (payload, ctx) -> MapClient.onTile(payload));
		ClientPlayNetworking.registerGlobalReceiver(LayerTileData.TYPE, (payload, ctx) -> LayerClient.onTile(payload));
		ClientPlayNetworking.registerGlobalReceiver(AroundData.TYPE, (payload, ctx) -> LayerClient.onAround(payload));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(PlannedWorldMod.MOD_ID, "field_panel"), FieldPanel::renderHud);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			MapClient.reset();
			LayerClient.reset();
			WorldOverlay.disable();
		});
		LevelRenderEvents.BEFORE_GIZMOS.register(WorldOverlay::render);
		ClientTickEvents.END_CLIENT_TICK.register(PlannedWorldClient::tick);
	}

	static KeyMapping openMapKey() {
		return openMap;
	}

	static KeyMapping panelKey() {
		return togglePanel;
	}

	static KeyMapping nextLayerKey() {
		return nextLayer;
	}

	static KeyMapping previousLayerKey() {
		return previousLayer;
	}

	private static void cycleLayer(Minecraft mc, int delta) {
		if (mc.player == null || mc.gui.screen() != null) {
			return;
		}
		LayerClient.step(delta);
		mc.player.sendOverlayMessage(Component.translatable("plannedworld.layer." + LayerClient.layer().id()));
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
		while (toggleOverlay.consumeClick()) {
			if (mc.player == null) {
				continue;
			}
			if (!MapClient.serverHasMod()) {
				mc.player.sendSystemMessage(Component.translatable("plannedworld.map.no_server_mod"));
				continue;
			}
			boolean on = WorldOverlay.toggle();
			if (on) {
				// Always ask: the server answers "unchanged" cheaply if the features are current
				MapClient.requestPlan();
			}
			mc.player.sendOverlayMessage(Component.translatable(on ? "plannedworld.overlay.on" : "plannedworld.overlay.off"));
		}
		while (togglePanel.consumeClick()) {
			if (mc.player == null) {
				continue;
			}
			if (!MapClient.serverHasMod()) {
				mc.player.sendSystemMessage(Component.translatable("plannedworld.map.no_server_mod"));
				continue;
			}
			LayerClient.togglePanel();
			if (LayerClient.panelVisible() && MapClient.state() != MapClient.State.READY) {
				// The panel needs the sea level and the permission check of the plan request
				MapClient.requestPlan();
			}
			mc.player.sendOverlayMessage(Component.translatable(LayerClient.panelVisible() ? "plannedworld.panel.on" : "plannedworld.panel.off"));
		}
		while (nextLayer.consumeClick()) {
			cycleLayer(mc, 1);
		}
		while (previousLayer.consumeClick()) {
			cycleLayer(mc, -1);
		}
		LayerClient.tick(mc);
		if (LayerClient.panelVisible() && (MapClient.state() == MapClient.State.DENIED || MapClient.state() == MapClient.State.NO_PLAN)) {
			LayerClient.togglePanel();
			if (mc.player != null) {
				mc.player.sendSystemMessage(Component.translatable(MapClient.state() == MapClient.State.DENIED
						? "plannedworld.map.denied" : "plannedworld.map.no_plan"));
			}
		}
		if (WorldOverlay.enabled()) {
			String problem = switch (MapClient.state()) {
				case DENIED -> "plannedworld.map.denied";
				case NO_PLAN -> "plannedworld.map.no_plan";
				case NO_RESOLUTION -> "plannedworld.map.no_resolution";
				default -> null;
			};
			if (problem != null && mc.player != null) {
				WorldOverlay.disable();
				mc.player.sendSystemMessage(Component.translatable(problem));
			}
		}
	}
}
