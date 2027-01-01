package umbra.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import umbra.client.mixin.MinecraftAccessor;

/**
 * Made for a trading room: buys glass from a librarian, crafts panes, sells them to a cartographer, and turns the profit into emerald blocks
 * that go into the shulker boxes placed around. A full one is broken, put in the lower of two double chests, and replaced by an empty one from
 * the upper chest. Over when there is no empty one left.
 */
public final class AutoTrade {
	/** Around the place where it was started. */
	private static final int TABLE_RADIUS = 6;
	private static final int SHULKER_RADIUS = 5;
	private static final int CHEST_RADIUS = 12;
	private static final int WALK_RADIUS = 14;
	private static final double MAX_DISTANCE = 18.0;
	private static final int STACK = 64;
	/** What one trip turns into panes that still fit in the inventory. */
	private static final int CAPITAL = 3 * STACK;
	/** Never turned into blocks, so that a bad trip does not mean breaking blocks back into emeralds. Less than a stack: it takes a slot. */
	private static final int RESERVE = 48;
	private static final int GLASS_PER_CRAFT = 6;
	private static final int PANES_PER_CRAFT = 16;
	private static final int BLOCK = 9;
	/** Fewer blocks are not worth opening a shulker box. */
	private static final int MIN_DEPOSIT = 8;
	/** A new customer pays more: a few small trips at a loss are what brings the price down. */
	private static final int MAX_LOSSES = 3;
	/** Servers ignore the recipe book after about twenty requests in a row: for more crafts than this, everything at once. */
	private static final int MAX_FILLS = 4;
	private static final int CRAFT_TRIES = 6;
	private static final int TIMEOUT = 60;
	private static final int OPEN_RETRY = 25;
	private static final int OPEN_TRIES = 8;
	private static final int AIM_DELAY = 3;
	private static final int WALK_TIMEOUT = 400;
	private static final int BREAK_TIMEOUT = 300;
	private static final int CLICK_DELAY = 2;
	/** Lets the content of a menu arrive. */
	private static final int READ_DELAY = 5;

	private static final Logger LOGGER = LoggerFactory.getLogger("umbra");
	private static final ArrayDeque<String> HISTORY = new ArrayDeque<>();

	private enum Step { PLAN, HOME, SELL, BUY, CRAFT, STORE, BREAK, PICK_UP, TAKE_EMPTY, DEPOSIT, PLACE }

	private enum Craft { CHOOSE, FILL, TAKE, WAIT }

	private static @Nullable LocalPlayer owner;
	private static @Nullable ClientLevel level;
	private static Vec3 home = Vec3.ZERO;
	private static float health;
	private static boolean keyReleased;
	private static Step step = Step.PLAN;
	/** Ticks spent waiting for the same thing. */
	private static int time;
	/** Ticks left before the next action. */
	private static int delay;

	/** The menu of the current step was opened. */
	private static boolean opened;
	private static int openTries;
	private static int sinceOpen;

	private static List<BlockPos> path = List.of();
	private static int pathIndex;
	private static int walkTime;
	private static int walkTries;
	private static @Nullable Vec3 target;

	private static final Set<Integer> USELESS_VILLAGERS = new HashSet<>();
	private static boolean outOfStock;
	private static @Nullable Villager villager;
	/** Panes for an emerald, or 0 before the first visit. */
	private static int panePrice;
	private static double gain;
	private static double glassPerEmerald;
	private static int losses;
	private static int toSpend;
	private static int emeraldsBefore;
	private static int lastCount;
	/** More emeralds than a trip can use: the rest becomes blocks. */
	private static boolean surplus;

	private static Craft craft = Craft.CHOOSE;
	private static @Nullable Item crafted;
	private static int fillsLeft;
	private static int craftTries;

	/** Shulker boxes with something else inside: never touched. */
	private static final Set<BlockPos> FOREIGN = new HashSet<>();
	private static @Nullable BlockPos shulker;
	private static Direction shulkerFacing = Direction.UP;
	private static boolean breaking;
	private static int fullBefore;
	private static final Set<BlockPos> CHECKED_CHESTS = new HashSet<>();
	/** The lower chest; its upper one is just above. */
	private static @Nullable BlockPos chest;
	private static boolean noEmptyLeft;

	private static int storedBlocks;
	private static int storedShulkers;

	private AutoTrade() {
	}

	static void tick(Minecraft client) {
		target = null;
		breaking = false;
		LocalPlayer player = client.player;

		if (!Feature.AUTO_TRADE.enabled()) {
			reset();
			return;
		}

		if (player == null || client.level == null || owner != null && (owner != player || level != client.level) || !player.isAlive()) {
			reset();
			Feature.AUTO_TRADE.change(false);
			return;
		}

		// Someone at the keyboard: any other menu pauses, moving stops.
		boolean working = owner != null && usesMenu() && client.screen instanceof AbstractContainerScreen<?>
				&& player.containerMenu != player.inventoryMenu;

		if (client.screen != null && !working || Freecam.active()) {
			return;
		}

		if (owner == null) {
			// AutoOpen may still be reading a chest.
			if (!isMoving(client) && player.containerMenu == player.inventoryMenu) {
				begin(client, player);
			}

			return;
		}

		float before = health;
		health = player.getHealth();
		boolean keyHeld = HeldKeys.isHeld(client, UmbraClient.AUTO_TRADE);

		if (isMoving(client)) {
			stop(client, "moved");
		} else if (working && keyHeld && keyReleased) {
			// The game does not send keys to the mod while a menu is open.
			stop(client, "key");
		} else if (health < before) {
			stop(client, "hurt");
		} else if (player.position().distanceTo(home) > MAX_DISTANCE) {
			stop(client, "far");
		} else if (opened && player.containerMenu == player.inventoryMenu) {
			stop(client, "closed");
		} else {
			keyReleased |= !keyHeld;
			time++;

			if (delay > 0) {
				delay--;
			} else {
				act(client, player);
			}
		}
	}

	private static boolean usesMenu() {
		return switch (step) {
			case SELL, BUY, CRAFT, STORE, TAKE_EMPTY, DEPOSIT -> true;
			default -> false;
		};
	}

	private static void begin(Minecraft client, LocalPlayer player) {
		// They would fight over the hand and the menus.
		Feature.AUTO_FARM.change(false);
		Feature.AUTO_ALCHEMY.change(false);
		owner = player;
		level = client.level;
		home = player.position();
		health = player.getHealth();
		keyReleased = false;
		USELESS_VILLAGERS.clear();
		FOREIGN.clear();
		CHECKED_CHESTS.clear();
		outOfStock = false;
		panePrice = 0;
		gain = 0;
		glassPerEmerald = 0;
		losses = 0;
		surplus = false;
		shulker = null;
		chest = null;
		noEmptyLeft = false;
		storedBlocks = 0;
		storedShulkers = 0;
		go(Step.PLAN, 0);

		// Better now than after an hour of trading.
		if (shulkers(player).isEmpty()) {
			stop(client, "shulker");
		} else if (chests().isEmpty()) {
			stop(client, "chest");
		}
	}

	private static void act(Minecraft client, LocalPlayer player) {
		switch (step) {
			case PLAN -> plan(client, player);
			case HOME -> {
				BlockPos cell = BlockPos.containing(home.x, home.y + 0.2, home.z);

				if (walk(client, player, distance(player, home) < 1, cell::equals, "path")) {
					if (noEmptyLeft && shulkers(player).isEmpty()) {
						finish(client);
					} else {
						go(Step.PLAN, CLICK_DELAY);
					}
				}
			}
			case SELL -> sell(client, player);
			case BUY -> buy(client, player);
			case CRAFT -> craft(client, player);
			case STORE -> store(client, player);
			case BREAK -> breakShulker(client, player);
			case PICK_UP -> pickUp(client, player);
			case TAKE_EMPTY -> takeEmpty(client, player);
			case DEPOSIT -> deposit(client, player);
			case PLACE -> place(client, player);
		}
	}

	/** Only looks at the inventory: it does not matter what it contained at the start. */
	private static void plan(Minecraft client, LocalPlayer player) {
		int emeralds = count(player, Items.EMERALD);
		int blocks = count(player, Items.EMERALD_BLOCK);
		boolean lossy = panePrice > 0 && gain > 0 && gain <= 1;

		if (panePrice == 0 || count(player, Items.GLASS_PANE) >= panePrice) {
			go(Step.SELL, 0);
		} else if (count(player, Items.GLASS) >= GLASS_PER_CRAFT || needsEmeralds(player)) {
			go(Step.CRAFT, 0);
		} else if (blocks >= MIN_DEPOSIT) {
			go(Step.STORE, 0);
		} else if (emeralds < STACK) {
			stop(client, "emeralds");
		} else if (lossy && losses >= MAX_LOSSES) {
			stop(client, "price");
		} else {
			go(Step.BUY, 0);
		}
	}

	// Villagers

	private static void sell(Minecraft client, LocalPlayer player) {
		MerchantMenu menu = openVillager(client, player, VillagerProfession.CARTOGRAPHER);

		if (menu == null) {
			return;
		}

		int index = findOffer(menu, Items.GLASS_PANE, Items.EMERALD);

		if (!checkOffer(client, player, menu, index)) {
			return;
		}

		MerchantOffer offer = menu.getOffers().get(index);
		int panes = count(player, Items.GLASS_PANE) + paid(menu, Items.GLASS_PANE);

		if (lastCount < 0) {
			panePrice = offer.getCostA().getCount();
			updateGain(0);
		}

		if (panes < panePrice) {
			player.closeContainer();
			go(Step.PLAN, READ_DELAY);
		} else {
			trade(client, player, menu, index, panes);
		}
	}

	/** What an emerald becomes after a whole trip. */
	private static void updateGain(double glass) {
		if (glass > 0) {
			glassPerEmerald = glass;
		}

		gain = panePrice > 0 ? glassPerEmerald * PANES_PER_CRAFT / GLASS_PER_CRAFT / panePrice : 0;
	}

	private static void buy(Minecraft client, LocalPlayer player) {
		MerchantMenu menu = openVillager(client, player, VillagerProfession.LIBRARIAN);

		if (menu == null) {
			return;
		}

		int index = findOffer(menu, Items.EMERALD, Items.GLASS);

		if (!checkOffer(client, player, menu, index)) {
			return;
		}

		MerchantOffer offer = menu.getOffers().get(index);
		int emeralds = count(player, Items.EMERALD) + paid(menu, Items.EMERALD);

		if (lastCount < 0) {
			updateGain((double) offer.getResult().getCount() / offer.getCostA().getCount());
			emeraldsBefore = emeralds;
			toSpend = amountToSpend(player, emeralds);

			if (gain > 1) {
				losses = 0;
			} else if (losses++ >= MAX_LOSSES) {
				stop(client, "price");
				return;
			}

			if (toSpend == 0) {
				stop(client, "full");
				return;
			}
		}

		if (emeraldsBefore - emeralds >= toSpend || emeralds < offer.getCostA().getCount()) {
			player.closeContainer();
			go(Step.PLAN, READ_DELAY);
		} else {
			trade(client, player, menu, index, emeralds);
		}
	}

	/** As many as the inventory can take once the glass has become panes. */
	private static int amountToSpend(LocalPlayer player, int emeralds) {
		int free = 0;
		int emeraldSlots = 0;
		int paneSlots = 0;
		boolean blockSlot = false;

		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			free += stack.isEmpty() ? 1 : 0;
			emeraldSlots += isPlain(stack, Items.EMERALD) ? 1 : 0;
			paneSlots += isPlain(stack, Items.GLASS_PANE) ? 1 : 0;
			blockSlot |= isPlain(stack, Items.EMERALD_BLOCK);
		}

		int glass = count(player, Items.GLASS);
		int panes = count(player, Items.GLASS_PANE);
		int most = gain > 1 ? CAPITAL : STACK;

		for (int amount = Math.min(most, emeralds / STACK * STACK); amount > 0; amount -= STACK) {
			int after = panes + (int) ((glass + amount * glassPerEmerald) / GLASS_PER_CRAFT) * PANES_PER_CRAFT;
			int needed = Mth.positiveCeilDiv(after, STACK) - paneSlots;

			// Without any partial stack, what is left in the villager's slot would have nowhere to go.
			if (after % STACK == 0) {
				needed++;
			}

			int left = emeralds - amount;
			boolean toBlocks = gain > 1 && (amount == CAPITAL || left >= STACK);
			int slotsLeft = Mth.positiveCeilDiv(left, STACK);

			// What is left becomes blocks before the panes are made: a stack of blocks and a few emeralds.
			if (toBlocks && left >= RESERVE + BLOCK) {
				slotsLeft = Math.min(slotsLeft, 1 + (blockSlot ? 0 : 1));
			}

			if (needed <= free + emeraldSlots - slotsLeft) {
				surplus = toBlocks;
				return amount;
			}
		}

		return 0;
	}

	/** One shift-click uses the whole stack given to the villager. */
	private static void trade(Minecraft client, LocalPlayer player, MerchantMenu menu, int index, int count) {
		if (count == lastCount) {
			if (time > TIMEOUT) {
				stop(client, "trade");
				return;
			}

			// Refused, or the server is slow: not at every tick.
			if (time % 10 != 0) {
				return;
			}
		} else {
			lastCount = count;
			time = 0;
		}

		menu.setSelectionHint(index);
		menu.tryMoveItems(index);
		player.connection.send(new ServerboundSelectTradePacket(index));
		client.gameMode.handleInventoryMouseClick(menu.containerId, 2, 0, ClickType.QUICK_MOVE, player);
		delay = CLICK_DELAY;
	}

	/** What is in the villager's slots still belongs to the player. */
	private static int paid(MerchantMenu menu, Item item) {
		int count = 0;

		for (int slot = 0; slot < 2; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			count += isPlain(stack, item) ? stack.getCount() : 0;
		}

		return count;
	}

	private static @Nullable MerchantMenu openVillager(Minecraft client, LocalPlayer player, ResourceKey<VillagerProfession> profession) {
		if (!opened && (villager == null || villager.isRemoved() || !isUseful(villager, profession))) {
			villager = client.level.getEntitiesOfClass(Villager.class, AABB.ofSize(home, 12, 6, 12), found -> isUseful(found, profession)).stream()
					.min(Comparator.comparingDouble(found -> found.position().distanceToSqr(home))).orElse(null);

			if (villager == null) {
				stop(client, outOfStock ? "stock" : profession == VillagerProfession.LIBRARIAN ? "librarian" : "cartographer");
				return null;
			}
		}

		Villager seller = villager;

		if (!opened) {
			AABB box = seller.getBoundingBox();
			double range = player.entityInteractionRange();

			if (!walk(client, player, player.isWithinEntityInteractionRange(seller, -0.2), cell -> canReach(player, cell, box, range), "villager")) {
				return null;
			}
		}

		if (!open(client, player, MerchantMenu.class, visiblePoint(player, seller), () -> clickOn(client, player, seller), "villager")) {
			return null;
		}

		MerchantMenu menu = (MerchantMenu) player.containerMenu;

		if (menu.getOffers().isEmpty()) {
			if (time > TIMEOUT) {
				stop(client, "villager");
			}

			return null;
		}

		return menu;
	}

	/** The same right click as the player's: some servers ignore anything else. */
	private static void clickOn(Minecraft client, LocalPlayer player, Villager seller) {
		if (client.hitResult instanceof EntityHitResult hit && hit.getEntity() == seller) {
			((MinecraftAccessor) client).umbra$startUseItem();
			return;
		}

		// Something is in the way of the crosshair.
		EntityHitResult hit = new EntityHitResult(seller, visiblePoint(player, seller));

		if (!client.gameMode.interactAt(player, seller, hit, InteractionHand.MAIN_HAND).consumesAction()) {
			client.gameMode.interact(player, seller, InteractionHand.MAIN_HAND);
		}

		player.swing(InteractionHand.MAIN_HAND);
	}

	/** Villagers are often half hidden by a block or a trapdoor. */
	private static Vec3 visiblePoint(LocalPlayer player, Villager seller) {
		Vec3 eye = player.getEyePosition();

		for (double height : new double[] {0.8, 0.55, 0.3, 0.95, 0.1}) {
			Vec3 point = seller.position().add(0, seller.getBbHeight() * height, 0);

			if (level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
				return point;
			}
		}

		return seller.getEyePosition();
	}

	private static boolean isUseful(Villager villager, ResourceKey<VillagerProfession> profession) {
		return villager.isAlive() && !villager.isBaby() && villager.getVillagerData().profession().is(profession)
				&& !USELESS_VILLAGERS.contains(villager.getId());
	}

	private static int findOffer(MerchantMenu menu, Item cost, Item result) {
		MerchantOffers offers = menu.getOffers();

		for (int i = 0; i < offers.size(); i++) {
			MerchantOffer offer = offers.get(i);

			if (isPlain(offer.getResult(), result) && offer.getCostA().is(cost) && offer.getCostB().isEmpty()) {
				return i;
			}
		}

		return -1;
	}

	/** Tries the next villager when this one does not sell it, or not any more. */
	private static boolean checkOffer(Minecraft client, LocalPlayer player, MerchantMenu menu, int index) {
		boolean sold = index >= 0;

		if (sold && !menu.getOffers().get(index).isOutOfStock()) {
			return true;
		}

		if (!sold || time > TIMEOUT) {
			outOfStock |= sold;
			USELESS_VILLAGERS.add(villager.getId());
			player.closeContainer();
			go(Step.PLAN, CLICK_DELAY);
		}

		return false;
	}

	// Crafting table

	private static void craft(Minecraft client, LocalPlayer player) {
		BlockPos table = nearest(TABLE_RADIUS, 3, pos -> level.getBlockState(pos).is(Blocks.CRAFTING_TABLE));

		if (table == null) {
			stop(client, "table");
			return;
		}

		if (!openBlock(client, player, table, CraftingMenu.class, "table")) {
			return;
		}

		AbstractContainerMenu menu = player.containerMenu;
		boolean ready = crafted != null && isPlain(menu.getSlot(0).getItem(), crafted);

		switch (craft) {
			case CHOOSE -> chooseCraft(client, player);
			case FILL -> {
				// The first time empties the grid, then each one adds a craft.
				if (fillsLeft-- > 0) {
					placeRecipe(client, player, crafted, false);
					delay = 1;
				} else {
					next(Craft.TAKE);
				}
			}
			case TAKE -> {
				if (ready) {
					client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, player);
					next(Craft.WAIT);
					craftTries = 0;
				} else if (time > TIMEOUT) {
					if (++craftTries > CRAFT_TRIES) {
						stop(client, "recipe");
					} else {
						// Asked too often: later, it works again.
						next(Craft.CHOOSE);
					}
				}
			}
			case WAIT -> {
				boolean empty = true;

				for (int slot = 1; slot < 10; slot++) {
					empty &= menu.getSlot(slot).getItem().isEmpty();
				}

				if (empty) {
					next(Craft.CHOOSE);
				} else if (time > TIMEOUT) {
					stop(client, "full");
				}
			}
		}
	}

	private static void chooseCraft(Minecraft client, LocalPlayer player) {
		int emeralds = count(player, Items.EMERALD);
		int blocks = count(player, Items.EMERALD_BLOCK);
		int glass = count(player, Items.GLASS);

		if (glass < GLASS_PER_CRAFT) {
			if (needsEmeralds(player)) {
				// Starting with blocks: back to emeralds, just enough for a trip.
				crafted = Items.EMERALD;
				fillsLeft = Math.min(blocks, Mth.positiveCeilDiv(CAPITAL + RESERVE - emeralds, BLOCK));

				if (canCraft(client, player)) {
					fill(client, player);
				}
			} else {
				player.closeContainer();
				go(Step.PLAN, CLICK_DELAY);
			}

			return;
		}

		// The emeralds of this trip are already spent: these are the profit. Unless the server refused some of the trades.
		if (surplus && emeralds <= emeraldsBefore - toSpend && emeralds >= RESERVE + BLOCK) {
			crafted = Items.EMERALD_BLOCK;
			fillsLeft = Math.min(STACK, (emeralds - RESERVE) / BLOCK);

			if (canCraft(client, player)) {
				fill(client, player);
			}

			return;
		} else {
			surplus = false;
			int crafts = Math.min(STACK, glass / GLASS_PER_CRAFT);
			int room = crafts * GLASS_PER_CRAFT / STACK * STACK;

			for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
				room += stack.isEmpty() ? STACK : isPlain(stack, Items.GLASS_PANE) ? STACK - stack.getCount() : 0;
			}

			// The game would throw the rest on the ground.
			if (room < crafts * PANES_PER_CRAFT) {
				if (panePrice > 0 && count(player, Items.GLASS_PANE) >= panePrice) {
					player.closeContainer();
					go(Step.SELL, CLICK_DELAY);
				} else {
					stop(client, "full");
				}

				return;
			}

			crafted = Items.GLASS_PANE;
		}

		if (canCraft(client, player)) {
			placeRecipe(client, player, crafted, true);
			next(Craft.TAKE);
		}
	}

	/** A few more than asked do not matter: the next sale brings emeralds, and the next trip turns them into blocks. */
	private static void fill(Minecraft client, LocalPlayer player) {
		if (fillsLeft <= MAX_FILLS) {
			next(Craft.FILL);
		} else {
			placeRecipe(client, player, crafted, true);
			next(Craft.TAKE);
		}
	}

	/** Not with panes left: selling them comes first, and brings emeralds. */
	private static boolean needsEmeralds(LocalPlayer player) {
		int emeralds = count(player, Items.EMERALD);
		return emeralds < STACK && emeralds + count(player, Items.EMERALD_BLOCK) * BLOCK >= STACK && count(player, Items.GLASS_PANE) < panePrice;
	}

	private static void next(Craft phase) {
		if (phase == Craft.FILL || phase == Craft.TAKE && craft == Craft.CHOOSE) {
			note("  craft " + crafted);
		}

		craft = phase;
		time = 0;
		delay = CLICK_DELAY;
	}

	private static boolean canCraft(Minecraft client, LocalPlayer player) {
		if (findRecipe(client, player, crafted) == null) {
			stop(client, "recipe");
			return false;
		}

		return true;
	}

	private static void placeRecipe(Minecraft client, LocalPlayer player, Item result, boolean all) {
		RecipeDisplayEntry recipe = findRecipe(client, player, result);

		if (recipe != null) {
			client.gameMode.handlePlaceRecipe(player.containerMenu.containerId, recipe.id(), all);
		}
	}

	/** Same as a click in the recipe book, which must know the recipe. */
	private static @Nullable RecipeDisplayEntry findRecipe(Minecraft client, LocalPlayer player, Item result) {
		ContextMap context = SlotDisplayContext.fromLevel(client.level);
		Item ingredient = result == Items.EMERALD ? Items.EMERALD_BLOCK : result == Items.EMERALD_BLOCK ? Items.EMERALD : Items.GLASS;

		for (RecipeCollection collection : player.getRecipeBook().getCollections()) {
			for (RecipeDisplayEntry entry : collection.getRecipes()) {
				// Emeralds also come out of furnaces.
				if (entry.craftingRequirements().isPresent()
						&& entry.craftingRequirements().get().stream().allMatch(needed -> needed.test(new ItemStack(ingredient)))
						&& entry.resultItems(context).stream().anyMatch(stack -> stack.is(result))) {
					return entry;
				}
			}
		}

		return null;
	}

	// Shulker boxes and chests

	private static void store(Minecraft client, LocalPlayer player) {
		if (!opened) {
			if (shulker == null || FOREIGN.contains(shulker) || !isShulker(shulker)) {
				shulker = shulkers(player).stream().findFirst().orElse(null);
			}

			if (shulker == null) {
				finish(client);
				return;
			}
		}

		if (!openBlock(client, player, shulker, AbstractContainerMenu.class, "shulker") || sinceOpen < READ_DELAY) {
			return;
		}

		AbstractContainerMenu menu = player.containerMenu;
		int stored = 0;
		int slots = 0;

		for (Slot slot : menu.slots) {
			if (slot.container == player.getInventory()) {
				continue;
			}

			slots++;

			if (isPlain(slot.getItem(), Items.EMERALD_BLOCK)) {
				stored += slot.getItem().getCount();
			} else if (slot.hasItem()) {
				FOREIGN.add(shulker);
				shulker = null;
				player.closeContainer();
				go(Step.PLAN, CLICK_DELAY);
				return;
			}
		}

		boolean full = stored >= slots * STACK;
		Slot blocks = find(menu, player, true, stack -> isPlain(stack, Items.EMERALD_BLOCK));

		if (blocks != null && !full) {
			if (time > 20 * TIMEOUT) {
				stop(client, "shulker");
				return;
			}

			int before = blocks.getItem().getCount();
			click(client, player, blocks);
			storedBlocks += before - blocks.getItem().getCount();
			delay = CLICK_DELAY;
			lastCount = -1;
			return;
		}

		// A moment for the server to disagree.
		if (lastCount != stored) {
			lastCount = stored;
			delay = READ_DELAY;
			return;
		}

		player.closeContainer();

		if (full) {
			fullBefore = countItems(player, AutoTrade::isFullShulker);
			shulkerFacing = level.getBlockState(shulker).getValue(ShulkerBoxBlock.FACING);
			go(Step.BREAK, READ_DELAY);
		} else {
			go(Step.PLAN, CLICK_DELAY);
		}
	}

	private static void breakShulker(Minecraft client, LocalPlayer player) {
		if (!isShulker(shulker)) {
			go(Step.PICK_UP, 0);
			return;
		}

		if (freeSlots(player) < 2) {
			stop(client, "full");
			return;
		}

		if (!walkToBlock(client, player, shulker, "shulker")) {
			return;
		}

		if (time > BREAK_TIMEOUT) {
			stop(client, "shulker");
			return;
		}

		breaking = true;
		Direction side = lookAt(player, Vec3.atCenterOf(shulker));

		if (client.gameMode.continueDestroyBlock(shulker, side)) {
			player.swing(InteractionHand.MAIN_HAND);
		}
	}

	/** For the mixin: without the attack key held, the game gives up at every tick. */
	public static boolean isBreaking() {
		return breaking;
	}

	private static void pickUp(Minecraft client, LocalPlayer player) {
		if (countItems(player, AutoTrade::isFullShulker) > fullBefore) {
			CHECKED_CHESTS.clear();
			go(Step.TAKE_EMPTY, CLICK_DELAY);
			return;
		}

		if (isShulker(shulker) && time > TIMEOUT) {
			// The server put it back.
			go(Step.BREAK, 0);
			return;
		}

		if (time > BREAK_TIMEOUT) {
			stop(client, "item");
			return;
		}

		Entity item = client.level.getEntitiesOfClass(ItemEntity.class, new AABB(shulker).inflate(5), found -> isFullShulker(found.getItem())).stream()
				.min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);

		if (item != null && time > 10) {
			walk(client, player, Math.hypot(player.getX() - item.getX(), player.getZ() - item.getZ()) < 1.2,
					cell -> Math.hypot(cell.getX() + 0.5 - item.getX(), cell.getZ() + 0.5 - item.getZ()) < 0.9 && Math.abs(cell.getY() - item.getY()) < 1.3,
					"item");
		}
	}

	private static void takeEmpty(Minecraft client, LocalPlayer player) {
		if (!opened) {
			if (noEmptyLeft || countItems(player, AutoTrade::isEmptyShulker) > 0) {
				go(Step.DEPOSIT, 0);
				return;
			}

			if (chest == null) {
				// The first pair whose upper chest has empty shulker boxes is the right one.
				BlockPos next = reachableChest(player);

				if (next == null) {
					noEmptyLeft = true;
					return;
				}

				chest = next;
			}
		}

		if (!openBlock(client, player, chest.above(), AbstractContainerMenu.class, "chest") || sinceOpen < READ_DELAY) {
			return;
		}

		if (countItems(player, AutoTrade::isEmptyShulker) > 0) {
			player.closeContainer();
			go(Step.DEPOSIT, READ_DELAY);
			return;
		}

		Slot empty = find(player.containerMenu, player, false, AutoTrade::isEmptyShulker);

		if (empty != null) {
			if (time > 3 * TIMEOUT) {
				stop(client, "chest");
				return;
			}

			click(client, player, empty);
			delay = READ_DELAY;
			return;
		}

		player.closeContainer();

		if (storedShulkers > 0) {
			noEmptyLeft = true;
			go(Step.DEPOSIT, READ_DELAY);
		} else {
			CHECKED_CHESTS.add(chest);
			chest = null;
			go(Step.TAKE_EMPTY, READ_DELAY);
		}
	}

	private static void deposit(Minecraft client, LocalPlayer player) {
		if (!opened && chest == null) {
			CHECKED_CHESTS.clear();
			chest = reachableChest(player);

			if (chest == null) {
				stop(client, "chest");
				return;
			}
		}

		if (!openBlock(client, player, chest, AbstractContainerMenu.class, "chest") || sinceOpen < READ_DELAY) {
			return;
		}

		Slot full = find(player.containerMenu, player, true, AutoTrade::isFullShulker);

		if (full != null) {
			if (time > TIMEOUT) {
				stop(client, "chest_full");
				return;
			}

			click(client, player, full);
			delay = READ_DELAY;
			return;
		}

		storedShulkers++;
		player.closeContainer();

		if (countItems(player, AutoTrade::isEmptyShulker) > 0) {
			go(Step.PLACE, READ_DELAY);
		} else {
			shulker = null;
			go(Step.HOME, READ_DELAY);
		}
	}

	private static void place(Minecraft client, LocalPlayer player) {
		if (isShulker(shulker)) {
			// Time for the server to take it back, in which case it is tried again.
			if (time > 20) {
				go(Step.HOME, READ_DELAY);
			}

			return;
		}

		if (!walkToBlock(client, player, shulker, "place") || sinceOpen++ % 20 != 0) {
			return;
		}

		if (openTries++ >= OPEN_TRIES) {
			stop(client, "place");
			return;
		}

		Inventory inventory = player.getInventory();
		int slot = -1;

		for (int i = inventory.getNonEquipmentItems().size() - 1; i >= 0; i--) {
			if (isEmptyShulker(inventory.getItem(i))) {
				slot = i;
			}
		}

		if (slot < 0) {
			stop(client, "place");
			return;
		}

		if (slot >= Inventory.getSelectionSize()) {
			int hotbar = inventory.getSelectedSlot();
			// Slots 9 to 35 have the same number in the menu.
			client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, slot, hotbar, ClickType.SWAP, player);
			slot = hotbar;
		}

		inventory.setSelectedSlot(slot);
		time = 0;
		// Same side as before when there is still something to lean on.
		Direction side = level.getBlockState(shulker.relative(shulkerFacing.getOpposite())).isAir() ? Direction.UP : shulkerFacing;
		BlockPos support = shulker.relative(side.getOpposite());
		Vec3 point = Vec3.atCenterOf(support).relative(side, 0.5);
		lookAt(player, point);
		client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(point, side, support, false));
		player.swing(InteractionHand.MAIN_HAND);
	}

	private static List<BlockPos> shulkers(LocalPlayer player) {
		return around(SHULKER_RADIUS, 3, pos -> isShulker(pos) && !FOREIGN.contains(pos));
	}

	private static @Nullable BlockPos reachableChest(LocalPlayer player) {
		double range = player.blockInteractionRange();
		return chests().stream().filter(pos -> !CHECKED_CHESTS.contains(pos))
				.filter(pos -> !findPath(player, cell -> canReach(player, cell, new AABB(pos.above()), range)).isEmpty()).findFirst().orElse(null);
	}

	/** Double chests with another one just above. */
	private static List<BlockPos> chests() {
		List<BlockPos> found = new ArrayList<>();

		for (BlockPos pos : around(CHEST_RADIUS, 4, pos -> isDoubleChest(pos) && isDoubleChest(pos.above()))) {
			// Only one half of each.
			if (!found.contains(ChestBlock.getConnectedBlockPos(pos, level.getBlockState(pos)))) {
				found.add(pos);
			}
		}

		return found;
	}

	private static boolean isDoubleChest(BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
	}

	private static boolean isShulker(BlockPos pos) {
		return level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock;
	}

	private static boolean isShulker(ItemStack stack) {
		return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ShulkerBoxBlock;
	}

	private static boolean isEmptyShulker(ItemStack stack) {
		return isShulker(stack) && !stack.has(DataComponents.CONTAINER_LOOT)
				&& stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream().findAny().isEmpty();
	}

	private static boolean isFullShulker(ItemStack stack) {
		return isShulker(stack) && stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream()
				.filter(content -> isPlain(content, Items.EMERALD_BLOCK) && content.getCount() == STACK).count() == ShulkerBoxBlockEntity.CONTAINER_SIZE;
	}

	// Menus

	private static boolean openBlock(Minecraft client, LocalPlayer player, BlockPos pos, Class<? extends AbstractContainerMenu> type, String reason) {
		if (!opened && !walkToBlock(client, player, pos, reason)) {
			return false;
		}

		return open(client, player, type, Vec3.atCenterOf(pos), () -> {
			Direction side = lookAt(player, Vec3.atCenterOf(pos));
			client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos).relative(side, 0.5), side, pos, false));
			player.swing(InteractionHand.MAIN_HAND);
		}, reason);
	}

	/** Returns whether the menu is there. */
	private static boolean open(Minecraft client, LocalPlayer player, Class<? extends AbstractContainerMenu> type, Vec3 look, Runnable use, String reason) {
		if (player.containerMenu != player.inventoryMenu && client.screen != null) {
			if (!type.isInstance(player.containerMenu)) {
				stop(client, reason);
				return false;
			}

			if (!opened) {
				opened = true;
				sinceOpen = 0;
				time = 0;
				delay = CLICK_DELAY;
				return false;
			}

			sinceOpen++;
			return true;
		}

		if (player.isShiftKeyDown()) {
			return false;
		}

		int wait = sinceOpen++ % OPEN_RETRY;

		if (wait == 0 && openTries++ >= OPEN_TRIES) {
			stop(client, reason);
			return false;
		}

		// The crosshair and the server must follow the view before the click.
		if (wait <= AIM_DELAY) {
			lookAt(player, look);
		}

		if (wait == AIM_DELAY) {
			use.run();
		}

		return false;
	}

	private static void click(Minecraft client, LocalPlayer player, Slot slot) {
		client.gameMode.handleInventoryMouseClick(player.containerMenu.containerId, slot.index, 0, ClickType.QUICK_MOVE, player);
	}

	private static @Nullable Slot find(AbstractContainerMenu menu, LocalPlayer player, boolean own, Predicate<ItemStack> filter) {
		for (Slot slot : menu.slots) {
			if (slot.container == player.getInventory() == own && filter.test(slot.getItem())) {
				return slot;
			}
		}

		return null;
	}

	/** Turns the view, and returns the side of the target that faces the player. */
	private static Direction lookAt(LocalPlayer player, Vec3 point) {
		Vec3 to = point.subtract(player.getEyePosition());
		float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
		// The short way round.
		player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()));
		player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
		return Direction.getApproximateNearest(to.reverse());
	}

	// Walking

	private static boolean walkToBlock(Minecraft client, LocalPlayer player, BlockPos pos, String reason) {
		AABB box = new AABB(pos);
		double range = player.blockInteractionRange();
		return walk(client, player, player.isWithinBlockInteractionRange(pos, -0.2), cell -> canReach(player, cell, box, range), reason);
	}

	private static boolean canReach(LocalPlayer player, BlockPos cell, AABB box, double range) {
		Vec3 eye = new Vec3(cell.getX() + 0.5, cell.getY() + player.getEyeHeight(Pose.STANDING), cell.getZ() + 0.5);
		return box.distanceToSqr(eye) < Mth.square(range - 0.6);
	}

	/** Returns whether the player is there, and otherwise takes the shortest way to the nearest cell that suits. */
	private static boolean walk(Minecraft client, LocalPlayer player, boolean there, Predicate<BlockPos> goal, String reason) {
		if (there) {
			path = List.of();
			walkTime = 0;
			walkTries = 0;
			return true;
		}

		if (path.isEmpty()) {
			path = findPath(player, goal);
			pathIndex = 0;

			if (path.isEmpty() || walkTries++ > 5) {
				stop(client, reason);
				return false;
			}
		}

		if (walkTime++ > WALK_TIMEOUT) {
			stop(client, "path");
			return false;
		}

		Vec3 next = Vec3.atBottomCenterOf(path.get(pathIndex));

		if (distance(player, next) < 0.25) {
			if (++pathIndex >= path.size()) {
				path = List.of();
				return false;
			}

			next = Vec3.atBottomCenterOf(path.get(pathIndex));
		}

		// Time spent walking is not time spent waiting.
		time = 0;
		target = next;
		return false;
	}

	/** Without jumping: the way back must be possible too. */
	private static List<BlockPos> findPath(LocalPlayer player, Predicate<BlockPos> goal) {
		BlockPos start = BlockPos.containing(player.getX(), player.getY() + 0.2, player.getZ());
		Map<BlockPos, BlockPos> from = new HashMap<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		from.put(start, start);
		queue.add(start);

		while (!queue.isEmpty()) {
			BlockPos cell = queue.remove();

			if (goal.test(cell)) {
				List<BlockPos> way = new ArrayList<>();

				for (BlockPos pos = cell; !pos.equals(start); pos = from.get(pos)) {
					way.add(pos);
				}

				// Already in the right cell, but not at its center.
				if (way.isEmpty()) {
					way.add(start);
				}

				Collections.reverse(way);
				return way;
			}

			double height = cell.equals(start) ? player.getY() : floor(cell);

			for (Direction direction : Direction.Plane.HORIZONTAL) {
				for (int dy = -1; dy <= 1; dy++) {
					BlockPos next = cell.relative(direction).above(dy);

					if (!from.containsKey(next) && next.distToCenterSqr(home) < WALK_RADIUS * WALK_RADIUS && canStand(player, next)
							&& Math.abs(floor(next) - height) <= 0.6) {
						from.put(next, cell);
						queue.add(next);
					}
				}
			}
		}

		return List.of();
	}

	/** The height of the ground in this cell, or NaN without any. */
	private static double floor(BlockPos cell) {
		VoxelShape inside = level.getBlockState(cell).getCollisionShape(level, cell);

		if (!inside.isEmpty()) {
			return cell.getY() + inside.max(Direction.Axis.Y);
		}

		VoxelShape below = level.getBlockState(cell.below()).getCollisionShape(level, cell.below());
		return below.isEmpty() ? Double.NaN : cell.getY() - 1 + below.max(Direction.Axis.Y);
	}

	private static boolean canStand(LocalPlayer player, BlockPos cell) {
		double height = floor(cell);

		// A fence below is higher than the cell's own floor.
		if (Double.isNaN(height) || height >= cell.getY() + 1 || height > cell.getY() && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
				|| !level.getFluidState(cell).isEmpty()) {
			return false;
		}

		return level.noCollision(player, player.getDimensions(Pose.STANDING)
				.makeBoundingBox(cell.getX() + 0.5, height + 0.001, cell.getZ() + 0.5));
	}

	/** The keys to press instead of the player's, or null. */
	public static @Nullable Input walkInput() {
		return target == null || owner == null ? null : AutoFarm.keysTowards(owner, target, false);
	}

	// Blocks around

	private static @Nullable BlockPos nearest(int radius, int height, Predicate<BlockPos> filter) {
		List<BlockPos> found = around(radius, height, filter);
		return found.isEmpty() ? null : found.getFirst();
	}

	/** The nearest first. */
	private static List<BlockPos> around(int radius, int height, Predicate<BlockPos> filter) {
		BlockPos center = BlockPos.containing(home);
		List<BlockPos> found = new ArrayList<>();

		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -height, -radius), center.offset(radius, height, radius))) {
			if (filter.test(pos)) {
				found.add(pos.immutable());
			}
		}

		found.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(home)));
		return found;
	}

	// Inventory

	/** Not the renamed or special ones that servers like to add. */
	private static boolean isPlain(ItemStack stack, Item item) {
		return stack.is(item) && stack.getComponentsPatch().isEmpty();
	}

	private static int count(LocalPlayer player, Item item) {
		return countItems(player, stack -> isPlain(stack, item));
	}

	private static int countItems(LocalPlayer player, Predicate<ItemStack> filter) {
		int count = 0;

		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			count += filter.test(stack) ? stack.getCount() : 0;
		}

		return count;
	}

	private static int freeSlots(LocalPlayer player) {
		int free = 0;

		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			free += stack.isEmpty() ? 1 : 0;
		}

		return free;
	}

	// Beginning and end

	/** Only written to the log when it stops. */
	private static void note(String event) {
		if (HISTORY.size() >= 80) {
			HISTORY.removeFirst();
		}

		LocalPlayer player = owner;
		HISTORY.add(event + (player == null ? "" : " e=" + count(player, Items.EMERALD) + " b=" + count(player, Items.EMERALD_BLOCK) + " g="
				+ count(player, Items.GLASS) + " p=" + count(player, Items.GLASS_PANE) + " price=" + panePrice + " free=" + freeSlots(player)));
	}

	private static void go(Step next, int wait) {
		note(next.name());
		step = next;
		time = 0;
		delay = wait;
		opened = false;
		openTries = 0;
		sinceOpen = 0;
		path = List.of();
		walkTime = 0;
		walkTries = 0;
		lastCount = -1;
		craft = Craft.CHOOSE;
		crafted = null;
		craftTries = 0;
	}

	private static void finish(Minecraft client) {
		end(client, Component.translatable("toast.umbra.trade.done"), 0xFF55FF55);
	}

	private static void stop(Minecraft client, String reason) {
		note("stopped at " + step + ", " + craft + ": " + reason + ", shulker boxes around: " + shulkers(client.player).size() + ", other content: "
				+ FOREIGN.size());
		LOGGER.info("Auto emeralds\n{}", String.join("\n", HISTORY));
		HISTORY.clear();
		end(client, Component.translatable("toast.umbra.trade." + reason), 0xFFFF5555);
	}

	private static void end(Minecraft client, Component title, int color) {
		if (opened && client.player != null && client.player.containerMenu != client.player.inventoryMenu) {
			client.player.closeContainer();
		}

		Component text = Component.translatable("toast.umbra.trade.summary", storedBlocks, storedShulkers);
		reset();
		Feature.AUTO_TRADE.change(false);
		client.getToastManager().addToast(new UmbraToast(new Object(), title, color, text, Feature.AUTO_TRADE.icon(), 6000));
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.8F));
	}

	private static void reset() {
		if (owner != null) {
			owner = null;
			level = null;
			villager = null;
			target = null;
			breaking = false;
			go(Step.PLAN, 0);
		}
	}

	private static boolean isMoving(Minecraft client) {
		for (KeyMapping key : new KeyMapping[] {client.options.keyUp, client.options.keyDown, client.options.keyLeft, client.options.keyRight,
				client.options.keyJump}) {
			if (HeldKeys.isHeld(client, key)) {
				return true;
			}
		}

		return false;
	}

	private static double distance(LocalPlayer player, Vec3 to) {
		return Math.hypot(player.getX() - to.x, player.getZ() - to.z);
	}
}
