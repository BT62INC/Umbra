package umbra.client;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

/**
 * A server only sends the content of a storage to a player who opens it. This opens the one being looked at, within normal reach,
 * without showing its screen, and closes it as soon as the content has arrived. {@link SeenMenus} remembers the content.
 */
public final class AutoOpen {
	/** Sweeping the view over a wall of chests should not open them all. */
	private static final int LOOK_TICKS = 4;
	private static final int TIMEOUT_TICKS = 60;
	private static final double PIGLIN_RANGE = 16;

	private static int waitingTicks;
	private static int hiddenTicks;
	private static @Nullable AbstractContainerMenu hiddenMenu;

	private AutoOpen() {
	}

	static void register() {
		// The player clicked something: the next menu is theirs, show it.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) {
				waitingTicks = 0;
			}

			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) {
				waitingTicks = 0;
			}

			return InteractionResult.PASS;
		});
	}

	static void tick(Minecraft client) {
		if (client.player == null || client.screen != null) {
			waitingTicks = 0;
		} else if (waitingTicks > 0) {
			waitingTicks--;
		}

		if (hiddenMenu != null) {
			if (client.player == null || client.player.containerMenu != hiddenMenu) {
				hiddenMenu = null;
			} else if (++hiddenTicks > TIMEOUT_TICKS) {
				close(client);
			}
		}
	}

	/** Returns whether the target has been opened. */
	static boolean open(Minecraft client, LookTarget target, int lookedTicks) {
		// The auto trader opens the same blocks: a hidden menu would close its own.
		if (!Feature.AUTO_OPEN.enabled() || Feature.AUTO_TRADE.enabled() || lookedTicks < LOOK_TICKS || waitingTicks > 0 || Freecam.active()
				|| client.player.containerMenu != client.player.inventoryMenu || client.player.isSpectator() || client.player.isSecondaryUseActive()
				|| client.player.isUsingItem() || client.gameMode.isDestroying() || client.options.keyUse.isDown()) {
			return false;
		}

		HitResult hit = client.hitResult;

		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK && target.equals(LookTarget.of(client.level, block.getBlockPos()))) {
			var blockEntity = client.level.getBlockEntity(block.getBlockPos());

			// Opening a trapped chest sends a redstone signal. An ender chest has a menu without being a MenuProvider.
			if (blockEntity instanceof TrappedChestBlockEntity || !(blockEntity instanceof MenuProvider || target instanceof LookTarget.EnderChest)
					|| piglinsNearby(client)) {
				return false;
			}

			client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, block);
		} else if (hit instanceof EntityHitResult entity && entity.getEntity() instanceof AbstractMinecartContainer minecart
				&& target.equals(LookTarget.of(minecart)) && !piglinsNearby(client)) {
			if (!client.gameMode.interactAt(client.player, minecart, entity, InteractionHand.MAIN_HAND).consumesAction()) {
				client.gameMode.interact(client.player, minecart, InteractionHand.MAIN_HAND);
			}
		} else {
			return false;
		}

		waitingTicks = TIMEOUT_TICKS;
		return true;
	}

	/** They attack players who open chests near them. */
	private static boolean piglinsNearby(Minecraft client) {
		return !client.level.getEntitiesOfClass(Piglin.class, client.player.getBoundingBox().inflate(PIGLIN_RANGE)).isEmpty();
	}

	/** Called when the server opens a menu. Returns true if its screen must not be shown. */
	public static boolean onMenuOpened(MenuType<?> type, int id) {
		Minecraft client = Minecraft.getInstance();

		if (waitingTicks <= 0 || Feature.AUTO_TRADE.enabled() || client.player == null || client.screen != null) {
			return false;
		}

		waitingTicks = 0;
		hiddenTicks = 0;
		hiddenMenu = type.create(id, client.player.getInventory());
		client.player.containerMenu = hiddenMenu;
		return true;
	}

	/** Called when the content of a menu has been received. */
	public static void onMenuContent(int id) {
		Minecraft client = Minecraft.getInstance();

		if (hiddenMenu != null && hiddenMenu.containerId == id && client.player != null && client.player.containerMenu == hiddenMenu) {
			SeenMenus.tick(client);
			close(client);
			Inspector.refreshNow();
		}
	}

	/** Like LocalPlayer.closeContainer(), but without closing a screen the player may have opened since. */
	private static void close(Minecraft client) {
		client.player.connection.send(new ServerboundContainerClosePacket(hiddenMenu.containerId));
		client.player.containerMenu = client.player.inventoryMenu;
		hiddenMenu = null;
	}
}
