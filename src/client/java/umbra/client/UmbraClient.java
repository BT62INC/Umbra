package umbra.client;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;

public final class UmbraClient implements ClientModInitializer {
	public static final String MOD_ID = "umbra";

	public static final KeyMapping MENU = new KeyMapping("key.umbra.menu", InputConstants.Type.KEYSYM, InputConstants.KEY_H,
			KeyMapping.Category.register(id("main")));

	/** Not named "panel" any more: that one was unbound by default, and the game remembers it. */
	public static final KeyMapping PANEL = new KeyMapping("key.umbra.full_panel", InputConstants.Type.KEYSYM, InputConstants.KEY_J, MENU.getCategory());
	public static final KeyMapping FAVORITES = new KeyMapping("key.umbra.favorites", InputConstants.Type.KEYSYM, InputConstants.KEY_K, MENU.getCategory());

	public static final KeyMapping AUTO_FARM = new KeyMapping("key.umbra.auto_farm", InputConstants.Type.KEYSYM, InputConstants.KEY_N, MENU.getCategory());
	public static final KeyMapping AUTO_ALCHEMY = new KeyMapping("key.umbra.auto_alchemy", InputConstants.Type.KEYSYM, InputConstants.KEY_U, MENU.getCategory());
	public static final KeyMapping AUTO_TRADE = new KeyMapping("key.umbra.auto_trade", InputConstants.Type.KEYSYM, InputConstants.KEY_I, MENU.getCategory());

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitializeClient() {
		KeyBindingHelper.registerKeyBinding(MENU);
		KeyBindingHelper.registerKeyBinding(PANEL);
		KeyBindingHelper.registerKeyBinding(FAVORITES);
		KeyBindingHelper.registerKeyBinding(AUTO_FARM);
		KeyBindingHelper.registerKeyBinding(AUTO_ALCHEMY);
		KeyBindingHelper.registerKeyBinding(AUTO_TRADE);

		HighlightTracker tracker = HighlightTracker.INSTANCE;
		ClientChunkEvents.CHUNK_LOAD.register(tracker::onChunkLoad);
		ClientChunkEvents.CHUNK_UNLOAD.register(tracker::onChunkUnload);
		ClientTickEvents.START_CLIENT_TICK.register(HeldKeys::tick);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Settings.loadOnce();
			boolean pressed = false;

			while (MENU.consumeClick()) {
				pressed = true;
			}

			if (pressed && client.player != null && client.screen == null) {
				client.setScreen(new RadialMenuScreen());
			}

			while (FAVORITES.consumeClick()) {
				if (client.player != null && client.screen == null) {
					client.setScreen(Feature.FAVORITES.isEmpty() ? SettingsScreen.toChooseFavorites(client) : new RadialMenuScreen(FAVORITES, true));
				}
			}

			while (PANEL.consumeClick()) {
				if (client.player != null && client.screen == null) {
					client.setScreen(new SettingsScreen());
				}
			}

			while (AUTO_FARM.consumeClick()) {
				if (client.player != null && client.screen == null) {
					Feature.AUTO_FARM.toggle();
				}
			}

			while (AUTO_ALCHEMY.consumeClick()) {
				if (client.player != null && client.screen == null) {
					Feature.AUTO_ALCHEMY.toggle();
				}
			}

			while (AUTO_TRADE.consumeClick()) {
				if (client.player != null && client.screen == null) {
					Feature.AUTO_TRADE.toggle();
				}
			}

			UpdateChecker.tick(client);
			Freecam.tick(client);
			SeenMenus.tick(client);
			AutoOpen.tick(client);
			AutoVault.tick(client);
			AutoFarm.tick(client);
			AutoAlchemy.tick(client);
			AutoTrade.tick(client);
			Inspector.tick(client);
			EntityHighlights.tick(client);
			ItemSearch.tick(client);
			PlayerSearch.tick(client);
			SpawnZones.tick(client);
			WardenAlert.tick(client);
			EnderChestMemory.tick(client);
			BaseFinder.tick(client);
			PlayerAlert.tick(client);
			FarPlayers.tick(client);
			CreeperAlert.tick(client);
			MobTargets.tick(client);
			Beacons.tick(client);
			Trail.tick(client);
			tracker.tick(client.level);
		});
		WorldRenderEvents.END_MAIN.register(HighlightRenderer::render);
		HudElementRegistry.addFirst(id("tracker_labels"), EntityHighlights::renderLabels);
		HudElementRegistry.addLast(id("look_info"), Inspector::render);
		HudElementRegistry.addLast(id("warden_alert"), WardenAlert::render);
		HudElementRegistry.addLast(id("explosions"), Explosions::render);
		SeenMenus.register();
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> BaseStore.save());
		AutoOpen.register();
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof AbstractContainerScreen<?>) {
				ScreenKeyboardEvents.allowKeyPress(screen).register((shown, key) -> key.key() != GLFW.GLFW_KEY_ESCAPE || !AutoTrade.pauseInFront(client));
			}
		});
		// Without this the game crashes on tooltips it does not know.
		TooltipComponentCallback.EVENT.register(data -> data instanceof ItemGrid.Tooltip tooltip ? tooltip : null);
		UpdateChecker.start();
	}
}
