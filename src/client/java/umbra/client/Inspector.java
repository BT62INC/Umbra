package umbra.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import umbra.client.mixin.AbstractVillagerAccessor;

/** Panel next to the crosshair with the content of the storage, the trades of the villager, or the horse or player being looked at. */
final class Inspector {
	private static final int REFRESH_TICKS = 10;
	private static final int PADDING = 5;
	private static final int TITLE_HEIGHT = 12;
	private static final int TRADE_ARROW_X = 40;
	private static final int TRADE_RESULT_X = 52;
	private static final int TRADE_TEXT_X = 74;
	private static final int LINE_TEXT_X = 21;
	private static final int LINE_MAX_WIDTH = 180;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int NOTE_COLOR = 0xFFA0A0A0;

	/** What is known about a target. {@code note} is a translation key, shown under the title. */
	record Content(List<ItemStack> items, List<MerchantOffer> trades, List<CreatureInfo.Line> lines, @Nullable String note) {
		static Content items(List<ItemStack> items, boolean remembered) {
			boolean empty = items.stream().allMatch(ItemStack::isEmpty);
			return new Content(empty ? List.of() : items, List.of(), List.of(), empty ? remembered ? "info.umbra.empty_seen" : "info.umbra.empty"
					: remembered ? "info.umbra.seen" : null);
		}

		static Content trades(List<MerchantOffer> trades, boolean remembered) {
			return new Content(List.of(), trades.stream().map(MerchantOffer::copy).toList(), List.of(), remembered ? "info.umbra.seen" : null);
		}

		static Content unknown(String note) {
			return new Content(List.of(), List.of(), List.of(), note);
		}

		static Content lines(List<CreatureInfo.Line> lines) {
			return new Content(List.of(), List.of(), lines, lines.isEmpty() ? "info.umbra.no_gear" : null);
		}
	}

	private static @Nullable LookTarget target;
	private static @Nullable Content content;
	private static int refreshIn;
	private static int lookedTicks;
	private static boolean opened;

	private Inspector() {
	}

	static void tick(Minecraft client) {
		boolean active = client.level != null && client.player != null && client.screen == null
				&& (Feature.CONTAINER_INFO.enabled() || Feature.VILLAGER_INFO.enabled()
						|| Feature.HORSE_INFO.enabled() || Feature.GEAR_INFO.enabled());
		LookTarget found = active ? LookTarget.find(client) : null;

		if (found == null || !found.equals(target)) {
			target = found;
			content = null;
			refreshIn = 0;
			lookedTicks = 0;
			opened = false;
		}

		// In singleplayer the content is read from the world, there is nothing to open.
		if (target != null && !(target instanceof LookTarget.Villager || target instanceof LookTarget.Creature) && !opened && client.getSingleplayerServer() == null) {
			opened = AutoOpen.open(client, target, lookedTicks++);
		}

		if (target != null && refreshIn-- <= 0) {
			refreshIn = REFRESH_TICKS;
			refresh(client, target);
		}
	}

	static void refreshNow() {
		refreshIn = 0;
	}

	private static void refresh(Minecraft client, LookTarget wanted) {
		if (wanted instanceof LookTarget.Creature creature) {
			content = Content.lines(CreatureInfo.read(creature.entity()));
			return;
		}

		if (wanted instanceof LookTarget.Villager villager && !canTrade(villager.entity())) {
			content = Content.unknown("info.umbra.no_trades");
			return;
		}

		IntegratedServer server = client.getSingleplayerServer();

		if (server == null) {
			content = fromClient(client, wanted);
			return;
		}

		var playerId = client.player.getUUID();

		// The world belongs to the server thread: read and copy there, then come back.
		server.execute(() -> {
			Content read = fromServer(server, server.getPlayerList().getPlayer(playerId), wanted);
			client.execute(() -> {
				if (wanted.equals(target)) {
					content = read;
				}
			});
		});
	}

	private static boolean canTrade(AbstractVillager entity) {
		return !entity.isBaby() && !(entity instanceof Villager villager
				&& (villager.getVillagerData().profession().is(VillagerProfession.NONE) || villager.getVillagerData().profession().is(VillagerProfession.NITWIT)));
	}

	private static @Nullable Content fromClient(Minecraft client, LookTarget wanted) {
		if (wanted instanceof LookTarget.Block block) {
			var blockEntity = client.level.getBlockEntity(block.pos());

			// The only storages whose content is sent to everyone, because it is visible in the world.
			if (blockEntity instanceof ShelfBlockEntity || blockEntity instanceof DecoratedPotBlockEntity) {
				return read((Container) blockEntity, blockEntity instanceof RandomizableContainer random && random.getLootTable() != null);
			} else if (!(blockEntity instanceof MenuProvider)) {
				return null;
			}
		}

		Content seen = SeenMenus.get(wanted);
		return seen != null ? seen : Content.unknown(!(wanted instanceof LookTarget.Villager) && Feature.AUTO_OPEN.enabled()
				? "info.umbra.come_closer" : "info.umbra.unknown");
	}

	private static @Nullable Content fromServer(IntegratedServer server, @Nullable ServerPlayer player, LookTarget wanted) {
		switch (wanted) {
			case LookTarget.Creature creature -> {
				return null;
			}
			case LookTarget.EnderChest chest -> {
				return player == null ? null : read(player.getEnderChestInventory(), false);
			}
			case LookTarget.Block block -> {
				ServerLevel level = server.getLevel(block.dimension());

				if (level == null || !level.isLoaded(block.pos()) || !(level.getBlockEntity(block.pos()) instanceof Container container)) {
					return null;
				}

				BlockState state = level.getBlockState(block.pos());
				boolean notGenerated = false;

				for (BlockPos half : LookTarget.halves(state, block.pos())) {
					notGenerated |= level.isLoaded(half) && level.getBlockEntity(half) instanceof RandomizableContainer random && random.getLootTable() != null;
				}

				if (state.getBlock() instanceof ChestBlock chestBlock && !notGenerated) {
					Container whole = ChestBlock.getContainer(chestBlock, state, level, block.pos(), true);
					container = whole == null ? container : whole;
				}

				return read(container, notGenerated);
			}
			case LookTarget.StorageEntity storage -> {
				ServerLevel level = server.getLevel(storage.dimension());
				return level != null && level.getEntity(storage.id()) instanceof ContainerEntity container
						? read(container, container.getContainerLootTable() != null) : null;
			}
			case LookTarget.Villager villager -> {
				ServerLevel level = server.getLevel(villager.dimension());

				if (level == null || !(level.getEntity(villager.id()) instanceof AbstractVillager entity)) {
					return null;
				}

				// Not getOffers(): it would create the trades.
				var offers = ((AbstractVillagerAccessor) entity).umbra$offers();
				return offers == null ? Content.unknown("info.umbra.trades_not_generated") : Content.trades(offers, false);
			}
		}
	}

	/** Reading a container that still has a loot table would generate its loot, so that case only gets a note. */
	private static Content read(Container container, boolean notGenerated) {
		if (notGenerated) {
			return Content.unknown("info.umbra.not_generated");
		}

		List<ItemStack> items = new ArrayList<>();

		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			items.add(container.getItem(slot).copy());
		}

		return Content.items(items, false);
	}

	static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();
		LookTarget shown = target;
		Content known = content;

		if (shown == null || known == null || client.screen != null || client.level == null) {
			return;
		}

		Font font = client.font;
		Component title = title(shown);
		Component note = known.note() == null ? null : Component.translatable(known.note());
		int bodyWidth = known.items().isEmpty() ? 0 : ItemGrid.width(known.items().size());
		int bodyHeight = known.items().isEmpty() ? 0 : ItemGrid.height(known.items().size());

		if (!known.trades().isEmpty()) {
			bodyHeight = known.trades().size() * ItemGrid.SLOT;

			for (MerchantOffer trade : known.trades()) {
				bodyWidth = Math.max(bodyWidth, TRADE_TEXT_X + font.width(tradeText(trade)));
			}
		}

		if (!known.lines().isEmpty()) {
			bodyHeight = known.lines().size() * ItemGrid.SLOT;

			for (CreatureInfo.Line line : known.lines()) {
				bodyWidth = Math.max(bodyWidth, LINE_TEXT_X + Math.min(LINE_MAX_WIDTH, font.width(line.text())));
			}
		}

		int headerHeight = TITLE_HEIGHT + (note == null ? 0 : TITLE_HEIGHT);
		int width = Math.max(bodyWidth, Math.max(font.width(title), note == null ? 0 : font.width(note))) + 2 * PADDING;
		int height = headerHeight + bodyHeight + 2 * PADDING - (bodyHeight == 0 ? 3 : 0);
		int left = Math.max(2, Math.min(graphics.guiWidth() / 2 + 14, graphics.guiWidth() - width - 2));
		int top = Math.max(2, (graphics.guiHeight() - height) / 2);
		graphics.fill(left, top, left + width, top + height, 0xD0101018);
		graphics.renderOutline(left, top, width, height, 0xFF6A4FC8);

		int x = left + PADDING;
		int y = top + PADDING;
		graphics.drawString(font, title, x, y, TEXT_COLOR);

		if (note != null) {
			graphics.drawString(font, note, x, y + TITLE_HEIGHT, NOTE_COLOR);
		}

		y += headerHeight;

		if (!known.items().isEmpty()) {
			ItemGrid.render(graphics, font, known.items(), x, y);
		}

		for (MerchantOffer trade : known.trades()) {
			renderTrade(graphics, font, trade, x, y);
			y += ItemGrid.SLOT;
		}

		for (CreatureInfo.Line line : known.lines()) {
			renderStack(graphics, font, line.icon(), x, y);
			graphics.drawString(font, font.plainSubstrByWidth(line.text(), LINE_MAX_WIDTH), x + LINE_TEXT_X, y + 4, line.color());
			y += ItemGrid.SLOT;
		}
	}

	private static Component title(LookTarget shown) {
		if (shown instanceof LookTarget.Villager seen && seen.entity() instanceof Villager villager && canTrade(villager)) {
			var data = villager.getVillagerData();
			Component level = Component.translatable("merchant.level." + data.level());
			Component job = Component.translatable("info.umbra.villager", data.profession().value().name(), level, data.level());
			return villager.hasCustomName() ? Component.empty().append(villager.getName()).append(" - ").append(job) : job;
		}

		return shown.name();
	}

	private static void renderTrade(GuiGraphics graphics, Font font, MerchantOffer trade, int x, int y) {
		renderStack(graphics, font, trade.getCostA(), x, y);
		renderStack(graphics, font, trade.getCostB(), x + ItemGrid.SLOT, y);
		graphics.drawString(font, "→", x + TRADE_ARROW_X, y + 4, trade.isOutOfStock() ? 0xFFFF5050 : TEXT_COLOR);
		renderStack(graphics, font, trade.getResult(), x + TRADE_RESULT_X, y);
		graphics.drawString(font, tradeText(trade), x + TRADE_TEXT_X, y + 4, trade.isOutOfStock() ? 0xFFFF5050 : NOTE_COLOR);
	}

	private static void renderStack(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
		graphics.renderItem(stack, x, y);
		graphics.renderItemDecorations(font, stack, x, y);
	}

	/** Enchantment of a sold book, or remaining stock. */
	private static Component tradeText(MerchantOffer trade) {
		ItemEnchantments enchantments = trade.getResult().getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);

		for (var enchantment : enchantments.entrySet()) {
			return Component.literal(Enchantment.getFullname(enchantment.getKey(), enchantment.getIntValue()).getString());
		}

		return trade.isOutOfStock() ? Component.translatable("info.umbra.out_of_stock")
				: Component.literal("x" + (trade.getMaxUses() - trade.getUses()));
	}
}
