package umbra.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** What is in the player's ender chest: read from the world in singleplayer, remembered from its last opening on a server. */
final class EnderChestMemory {
	private static final int REFRESH_TICKS = 10;
	private static final LookTarget KEY = new LookTarget.EnderChest(Component.empty());

	private static @Nullable List<ItemStack> items;
	private static int refreshIn;

	private EnderChestMemory() {
	}

	/** Null as long as it is not known. */
	static @Nullable List<ItemStack> items() {
		return items;
	}

	static void tick(Minecraft client) {
		if (client.player == null || !Feature.ENDER_CHEST_INFO.enabled()) {
			items = null;
			refreshIn = 0;
			return;
		}

		// Only useful for tooltips.
		if (client.screen == null || refreshIn-- > 0) {
			return;
		}

		refreshIn = REFRESH_TICKS;
		IntegratedServer server = client.getSingleplayerServer();

		if (server == null) {
			Inspector.Content seen = SeenMenus.get(KEY);
			items = seen == null ? null : seen.items();
			return;
		}

		var id = client.player.getUUID();
		server.execute(() -> {
			var player = server.getPlayerList().getPlayer(id);

			if (player != null) {
				List<ItemStack> copy = new ArrayList<>();

				for (int slot = 0; slot < player.getEnderChestInventory().getContainerSize(); slot++) {
					copy.add(player.getEnderChestInventory().getItem(slot).copy());
				}

				client.execute(() -> items = client.player == null ? null : copy);
			}
		});
	}
}
