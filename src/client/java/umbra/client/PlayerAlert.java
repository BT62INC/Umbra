package umbra.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Warns when a player who is not a friend comes close. */
final class PlayerAlert {
	/** Someone who comes and goes is announced again only after having been away for this long. */
	private static final int FORGET_TICKS = 600;

	private static final Map<UUID, Integer> LAST_SEEN = new HashMap<>();
	private static @Nullable ClientLevel level;
	private static int ticks;

	private PlayerAlert() {
	}

	static void tick(Minecraft client) {
		if (client.level == null || client.player == null || !Feature.PLAYER_ALERT.enabled()) {
			LAST_SEEN.clear();
			return;
		}

		if (level != client.level) {
			level = client.level;
			LAST_SEEN.clear();
		}

		ticks++;

		for (AbstractClientPlayer player : level.players()) {
			String name = player.getGameProfile().name();

			// Characters made by a server are often players missing from the list of players.
			if (player == client.player || Filters.FRIENDS.contains(name) || client.player.connection.getPlayerInfo(player.getUUID()) == null
					|| !Distance.PLAYER_ALERT.isUnlimited() && !player.closerThan(client.player, Distance.PLAYER_ALERT.value())) {
				continue;
			}

			Integer last = LAST_SEEN.put(player.getUUID(), ticks);

			if (last == null || ticks - last > FORGET_TICKS) {
				Component text = Component.translatable("toast.umbra.player", Math.round(player.distanceTo(client.player)));
				client.getToastManager().addToast(new UmbraToast(player.getUUID(), Component.literal(name), 0xFFFF5555, text, new ItemStack(Items.PLAYER_HEAD), 5000));
				// Also in the middle of the screen: the corner is easy to miss.
				client.player.displayClientMessage(Component.literal(name + " - ").append(text).withStyle(ChatFormatting.RED), true);
				client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.8F));
			}
		}
	}
}
