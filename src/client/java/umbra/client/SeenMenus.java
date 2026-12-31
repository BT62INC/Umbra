package umbra.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

/**
 * A server only sends the content of a storage, or the trades of a villager, while the player has it open.
 * This remembers what was seen then, until the player leaves the server.
 */
final class SeenMenus {
	private static final Object ENDER_CHEST = new Object();
	/** How long the server may take to open the menu after a click. */
	private static final int OPENING_TICKS = 60;

	private static final Map<Object, Inspector.Content> SEEN = new HashMap<>();
	private static @Nullable ClientPacketListener connection;
	private static List<Object> clicked = List.of();
	private static int clickedTicksAgo;
	private static @Nullable AbstractContainerMenu openMenu;
	private static List<Object> openKeys = List.of();

	private SeenMenus() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) {
				BlockPos pos = hit.getBlockPos();

				if (level.getBlockEntity(pos) instanceof EnderChestBlockEntity) {
					click(List.of(ENDER_CHEST));
				} else {
					click(LookTarget.halves(level.getBlockState(pos), pos).stream()
							.<Object>map(half -> GlobalPos.of(level.dimension(), half.immutable())).toList());
				}
			}

			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) {
				click(List.of(entity.getUUID()));
			}

			return InteractionResult.PASS;
		});
	}

	private static void click(List<Object> keys) {
		clicked = keys;
		clickedTicksAgo = 0;
	}

	static void tick(Minecraft client) {
		if (client.getConnection() != connection) {
			connection = client.getConnection();
			SEEN.clear();
			clicked = List.of();
			openMenu = null;
		}

		if (client.player == null) {
			return;
		}

		AbstractContainerMenu menu = client.player.containerMenu;

		if (++clickedTicksAgo > OPENING_TICKS) {
			clicked = List.of();
		}

		if (menu == client.player.inventoryMenu) {
			openMenu = null;
			return;
		}

		if (menu != openMenu) {
			openMenu = menu;
			openKeys = clicked;
			clicked = List.of();
		}

		if (!openKeys.isEmpty()) {
			Inspector.Content content = read(client, menu);
			openKeys.forEach(key -> SEEN.put(key, content));
		}
	}

	private static Inspector.Content read(Minecraft client, AbstractContainerMenu menu) {
		if (menu instanceof MerchantMenu merchant) {
			return Inspector.Content.trades(merchant.getOffers(), true);
		}

		List<ItemStack> items = new ArrayList<>();

		for (Slot slot : menu.slots) {
			if (slot.container != client.player.getInventory() && !(slot.container instanceof ResultContainer)) {
				items.add(slot.getItem().copy());
			}
		}

		return Inspector.Content.items(items, true);
	}

	static void forEachVillager(BiConsumer<UUID, List<MerchantOffer>> action) {
		SEEN.forEach((key, content) -> {
			if (key instanceof UUID id && !content.trades().isEmpty()) {
				action.accept(id, content.trades());
			}
		});
	}

	static void forEachBlock(BiConsumer<GlobalPos, List<ItemStack>> action) {
		SEEN.forEach((key, content) -> {
			if (key instanceof GlobalPos pos) {
				action.accept(pos, content.items());
			}
		});
	}

	static Inspector.@Nullable Content get(LookTarget target) {
		return SEEN.get(switch (target) {
			case LookTarget.Block block -> GlobalPos.of(block.dimension(), block.pos());
			case LookTarget.EnderChest chest -> ENDER_CHEST;
			case LookTarget.StorageEntity entity -> entity.id();
			case LookTarget.Villager villager -> villager.id();
			case LookTarget.Creature creature -> creature.id();
		});
	}
}
