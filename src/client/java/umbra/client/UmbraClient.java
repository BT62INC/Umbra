package umbra.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;

public final class UmbraClient implements ClientModInitializer {
	public static final String MOD_ID = "umbra";

	public static final KeyMapping MENU = new KeyMapping("key.umbra.menu", InputConstants.Type.KEYSYM, InputConstants.KEY_H,
			KeyMapping.Category.register(id("main")));

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitializeClient() {
		KeyBindingHelper.registerKeyBinding(MENU);

		HighlightTracker tracker = HighlightTracker.INSTANCE;
		ClientChunkEvents.CHUNK_LOAD.register(tracker::onChunkLoad);
		ClientChunkEvents.CHUNK_UNLOAD.register(tracker::onChunkUnload);
		ClientTickEvents.START_CLIENT_TICK.register(HeldKeys::tick);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			boolean pressed = false;

			while (MENU.consumeClick()) {
				pressed = true;
			}

			if (pressed && client.player != null && client.screen == null) {
				client.setScreen(new RadialMenuScreen());
			}

			UpdateChecker.tick(client);
			Freecam.tick(client);
			SeenMenus.tick(client);
			AutoOpen.tick(client);
			Inspector.tick(client);
			EntityHighlights.tick(client);
			tracker.tick(client.level);
		});
		WorldRenderEvents.END_MAIN.register(HighlightRenderer::render);
		HudElementRegistry.addFirst(id("tracker_labels"), EntityHighlights::renderLabels);
		HudElementRegistry.addLast(id("look_info"), Inspector::render);
		SeenMenus.register();
		AutoOpen.register();
		// Without this the game crashes on tooltips it does not know.
		TooltipComponentCallback.EVENT.register(data -> data instanceof ItemGrid.Tooltip tooltip ? tooltip : null);
		UpdateChecker.start();
	}
}
