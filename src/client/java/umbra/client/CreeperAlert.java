package umbra.client;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Two notes when a creeper in plain sight comes close, even from behind, then an alarm that speeds up while it is about to blow up. */
final class CreeperAlert {
	private static final int FORGET_TICKS = 200;
	private static final int SECOND_NOTE_TICKS = 3;
	private static final double ALARM_RANGE = 12;

	private static final Int2IntOpenHashMap LAST_SEEN = new Int2IntOpenHashMap();
	private static @Nullable ClientLevel level;
	private static int ticks;
	private static int secondNoteIn;
	private static int alarmIn;

	private CreeperAlert() {
	}

	static void tick(Minecraft client) {
		if (level != client.level || !Feature.CREEPER_ALERT.enabled()) {
			level = client.level;
			LAST_SEEN.clear();
			secondNoteIn = 0;
		}

		if (level == null || client.player == null || !client.player.isAlive() || client.isPaused() || !Feature.CREEPER_ALERT.enabled()) {
			return;
		}

		ticks++;
		float swelling = 0;

		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof Creeper creeper) || !creeper.isAlive()) {
				continue;
			}

			if (creeper.getSwellDir() > 0 && creeper.closerThan(client.player, ALARM_RANGE)) {
				swelling = Math.max(swelling, Math.max(0.01F, creeper.getSwelling(1)));
			}

			// Not the ones in the caves below.
			if (creeper.closerThan(client.player, Distance.CREEPER_ALERT.value()) && client.player.hasLineOfSight(creeper)) {
				boolean known = LAST_SEEN.containsKey(creeper.getId()) && ticks - LAST_SEEN.get(creeper.getId()) <= FORGET_TICKS;
				LAST_SEEN.put(creeper.getId(), ticks);

				if (!known) {
					client.getToastManager().addToast(new UmbraToast(CreeperAlert.class, Component.translatable("toast.umbra.creeper"), 0xFF55FF55,
							Component.translatable("toast.umbra.creeper.distance", Math.round(creeper.distanceTo(client.player))), new ItemStack(Items.CREEPER_HEAD), 3000));
					play(client, 1.0F);
					secondNoteIn = SECOND_NOTE_TICKS;
				}
			}
		}

		if (secondNoteIn > 0 && --secondNoteIn == 0) {
			play(client, 1.5F);
		}

		if (swelling == 0) {
			alarmIn = 0;
		} else if (alarmIn-- <= 0) {
			play(client, Math.min(2, 1.2F + swelling * 0.8F));
			alarmIn = swelling > 0.5F ? 1 : 3;
		}
	}

	private static void play(Minecraft client, float pitch) {
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, pitch));
	}
}
