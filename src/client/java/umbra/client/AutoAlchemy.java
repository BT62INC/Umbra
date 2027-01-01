package umbra.client;

import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.Vec3;

/**
 * Made for servers with a /shop menu and an alchemy skill: buys as many splash potions of fire resistance as there are free slots, throws them
 * where the player looks, and starts again until the budget is spent. The money is the one of the server's game.
 */
final class AutoAlchemy {
	private static final String SHOP_COMMAND = "shop";
	/** "+1", "+16", "-32": the buttons that change the amount. */
	private static final Pattern AMOUNT = Pattern.compile("([+-])\\s*(\\d+)");
	private static final Pattern PRICE = Pattern.compile("\\$\\s*(\\d[\\d.,]*)|(\\d[\\d.,]*)\\s*\\$");
	/** The shop does not sell more at once. */
	private static final int MAX_AMOUNT = 64;
	private static final int TIMEOUT = 100;
	/** Between two clicks in the shop. */
	private static final int CLICK_DELAY = 4;
	private static final double MAX_DISTANCE = 6.0;
	/** The price may go up by a tenth before it is worth asking the player. */
	private static final double MAX_PRICE_RISE = 1.1;

	private enum Step { THROW, CATEGORY, POTION, AMOUNT, PAID }

	private static @Nullable LocalPlayer owner;
	private static @Nullable ClientLevel level;
	private static Vec3 home = Vec3.ZERO;
	private static float health;
	private static Step step = Step.THROW;
	/** Ticks spent waiting for the same thing. */
	private static int time;
	/** Ticks left before the next action. */
	private static int delay;
	private static boolean shopSeen;
	/** The amount the last click must lead to, or 0. */
	private static int expected;
	private static int potionsBefore;
	private static int bought;
	/** Throws left before deciding that the server refuses them. */
	private static int throwsLeft;
	private static int thrown;
	private static double unitPrice;
	private static double spent;

	private AutoAlchemy() {
	}

	static void tick(Minecraft client) {
		LocalPlayer player = client.player;

		if (!Feature.AUTO_ALCHEMY.enabled()) {
			owner = null;
			level = null;
			return;
		}

		if (player == null || client.level == null || owner != null && (owner != player || level != client.level) || !player.isAlive()) {
			owner = null;
			level = null;
			Feature.AUTO_ALCHEMY.change(false);
			return;
		}

		// Someone at the keyboard: any other menu pauses, moving stops.
		boolean shopping = owner != null && step != Step.THROW && client.screen instanceof AbstractContainerScreen<?>;

		if (client.screen != null && !shopping || Freecam.active()) {
			return;
		}

		boolean moving = client.screen == null && isMoving(client);

		if (owner == null) {
			if (!moving) {
				begin(client, player);
			}

			return;
		}

		float before = health;
		health = player.getHealth();

		if (moving) {
			stop(client, "moved");
		} else if (health < before) {
			stop(client, "hurt");
		} else if (Math.hypot(player.getX() - home.x, player.getZ() - home.z) > MAX_DISTANCE) {
			stop(client, "far");
		} else {
			time++;

			if (delay > 0) {
				delay--;
			} else if (step == Step.THROW) {
				throwNext(client, player);
			} else {
				shop(client, player);
			}
		}
	}

	private static void begin(Minecraft client, LocalPlayer player) {
		// Both would fight over the hand and the menus.
		Feature.AUTO_FARM.change(false);
		Feature.AUTO_TRADE.change(false);
		owner = player;
		level = client.level;
		home = player.position();
		health = player.getHealth();
		thrown = 0;
		spent = 0;
		unitPrice = 0;
		startThrowing(player);
	}

	private static void startThrowing(LocalPlayer player) {
		throwsLeft = countPotions(player) + 10;
		go(Step.THROW, 0);
	}

	/** The view is left to the player, who chooses where the potions land. */
	private static void throwNext(Minecraft client, LocalPlayer player) {
		Inventory inventory = player.getInventory();
		int slot = find(inventory, AutoAlchemy::isPotion);

		if (slot < 0) {
			openShop(client, player);
			return;
		}

		if (throwsLeft-- <= 0) {
			stop(client, "throw");
			return;
		}

		if (slot >= Inventory.getSelectionSize()) {
			int free = find(inventory, ItemStack::isEmpty);

			if (free < 0 || free >= Inventory.getSelectionSize()) {
				stop(client, "hotbar");
				return;
			}

			// Slots 9 to 35 have the same number in the menu.
			client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, slot, free, ClickType.SWAP, player);
			slot = free;
		}

		inventory.setSelectedSlot(slot);

		if (client.gameMode.useItem(player, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success) {
			player.swing(InteractionHand.MAIN_HAND);
			thrown++;
		}

		// Two and three ticks in turn: eight a second.
		delay = 1 + thrown % 2;
	}

	private static void openShop(Minecraft client, LocalPlayer player) {
		Inventory inventory = player.getInventory();
		int free = find(inventory, ItemStack::isEmpty);

		if (free < 0 || free >= Inventory.getSelectionSize()) {
			stop(client, "hotbar");
		} else if (unitPrice > 0 && spent + unitPrice > budget()) {
			finish(client);
		} else {
			shopSeen = false;
			player.connection.sendCommand(SHOP_COMMAND);
			go(Step.CATEGORY, CLICK_DELAY);
		}
	}

	private static void shop(Minecraft client, LocalPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		boolean open = menu != player.inventoryMenu && client.screen != null;

		if (step == Step.PAID) {
			checkPurchase(client, player, open);
			return;
		}

		if (time > TIMEOUT || shopSeen && !open) {
			// Closed by the player or the server, or not the shop this was made for.
			stop(client, "shop");
			return;
		}

		// The server takes back what a click seems to have picked up: until then, the menu is not up to date.
		if (!open || !menu.getCarried().isEmpty()) {
			return;
		}

		shopSeen = true;

		switch (step) {
			case CATEGORY -> {
				Slot category = findInShop(player, AutoAlchemy::isCategory);

				if (category != null) {
					click(client, player, category);
					go(Step.POTION, CLICK_DELAY);
				}
			}
			case POTION -> {
				Slot potion = findInShop(player, AutoAlchemy::isPotion);

				if (potion != null) {
					click(client, player, potion);
					expected = 0;
					go(Step.AMOUNT, CLICK_DELAY);
				}
			}
			case AMOUNT -> chooseAmount(client, player);
			default -> { }
		}
	}

	private static void chooseAmount(Minecraft client, LocalPlayer player) {
		Slot buy = findInShop(player, AutoAlchemy::isBuyButton);
		Slot shown = findInShop(player, AutoAlchemy::isPotion);

		if (buy == null || shown == null) {
			return;
		}

		int amount = shown.getItem().getCount();
		double total = price(buy.getItem());

		if (expected > 0 && amount != expected || total <= 0) {
			return;
		}

		double unit = total / amount;

		if (unitPrice == 0) {
			unitPrice = unit;
		} else if (unit > unitPrice * MAX_PRICE_RISE) {
			stop(client, "price");
			return;
		}

		int free = 0;

		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			free += stack.isEmpty() ? 1 : 0;
		}

		// The small margin is for rounding: 5 potions at 10 are worth 50.
		int wanted = Math.min(Math.min(free, MAX_AMOUNT), (int) ((budget() - spent) / unit + 1.0E-6));

		if (wanted <= 0) {
			player.closeContainer();
			finish(client);
			return;
		}

		if (amount != wanted) {
			Slot button = null;
			int best = 0;

			for (Slot slot : player.containerMenu.slots) {
				int change = slot.container == player.getInventory() ? 0 : amountChange(slot.getItem());

				if (change != 0 && Integer.signum(change) == Integer.signum(wanted - amount) && Math.abs(change) <= Math.abs(wanted - amount)
						&& Math.abs(change) > Math.abs(best)) {
					best = change;
					button = slot;
				}
			}

			if (button != null) {
				click(client, player, button);
				expected = amount + best;
				go(Step.AMOUNT, CLICK_DELAY);
			}

			return;
		}

		potionsBefore = countPotions(player);
		bought = amount;
		// Counted from the click: a purchase must never be forgotten.
		spent += total;
		click(client, player, buy);
		go(Step.PAID, CLICK_DELAY);
	}

	private static void checkPurchase(Minecraft client, LocalPlayer player, boolean open) {
		int received = countPotions(player) - potionsBefore;

		// Fewer than expected is fine after a while: some may have landed on the ground.
		if (received < bought && (received <= 0 || time < TIMEOUT / 2) && time < TIMEOUT) {
			return;
		}

		if (open) {
			player.closeContainer();
		}

		if (received <= 0) {
			stop(client, "buy");
		} else {
			startThrowing(player);
			delay = CLICK_DELAY;
		}
	}

	private static void click(Minecraft client, LocalPlayer player, Slot slot) {
		client.gameMode.handleInventoryMouseClick(player.containerMenu.containerId, slot.index, 0, ClickType.PICKUP, player);
	}

	private static void go(Step next, int wait) {
		step = next;
		time = 0;
		delay = wait;
	}

	private static int budget() {
		return Distance.ALCHEMY_BUDGET.value();
	}

	private static void finish(Minecraft client) {
		end(client, Component.translatable("toast.umbra.alchemy.done"), 0xFF55FF55,
				Component.translatable("toast.umbra.alchemy.summary", thrown, Math.round(spent)));
	}

	private static void stop(Minecraft client, String reason) {
		if (step != Step.THROW && client.player != null && client.player.containerMenu != client.player.inventoryMenu) {
			client.player.closeContainer();
		}

		end(client, Component.translatable("toast.umbra.alchemy.stopped"), 0xFFFF5555, Component.translatable("toast.umbra.alchemy." + reason));
	}

	private static void end(Minecraft client, Component title, int color, Component text) {
		owner = null;
		level = null;
		Feature.AUTO_ALCHEMY.change(false);
		client.getToastManager().addToast(new UmbraToast(new Object(), title, color, text, Feature.AUTO_ALCHEMY.icon(), 6000));
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.8F));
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

	/** Not the one that lasts 8 minutes, which has another price. */
	private static boolean isPotion(ItemStack stack) {
		PotionContents contents = stack.is(Items.SPLASH_POTION) ? stack.get(DataComponents.POTION_CONTENTS) : null;
		return contents != null && contents.is(Potions.FIRE_RESISTANCE);
	}

	private static boolean isCategory(ItemStack stack) {
		return stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION) || name(stack).contains("potion");
	}

	/** Next to it, "buy stacks?" shows no price. */
	private static boolean isBuyButton(ItemStack stack) {
		return (stack.is(Items.PAPER) || name(stack).startsWith("acheter") || name(stack).startsWith("buy")) && price(stack) > 0;
	}

	private static int amountChange(ItemStack stack) {
		Matcher matcher = AMOUNT.matcher(name(stack));
		return matcher.matches() && matcher.group(2).length() < 4 ? Integer.parseInt(matcher.group(1) + matcher.group(2)) : 0;
	}

	private static String name(ItemStack stack) {
		return stack.isEmpty() ? "" : ChatFormatting.stripFormatting(stack.getHoverName().getString()).strip().toLowerCase(Locale.ROOT);
	}

	/** The first price of the description, or 0. */
	private static double price(ItemStack stack) {
		for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
			Matcher matcher = PRICE.matcher(ChatFormatting.stripFormatting(line.getString()));

			if (matcher.find()) {
				return parsePrice(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
			}
		}

		return 0;
	}

	/** Reads "29.05", "1,045.80", "1.045,80" and "1,045". */
	static double parsePrice(String text) {
		int last = Math.max(text.lastIndexOf('.'), text.lastIndexOf(','));
		int decimals = text.length() - last - 1;
		boolean cents = last >= 0 && (decimals == 1 || decimals == 2);
		String whole = (cents ? text.substring(0, last) : text).replaceAll("[.,]", "");
		return Double.parseDouble(cents ? whole + "." + text.substring(last + 1) : whole);
	}

	private static @Nullable Slot findInShop(LocalPlayer player, Predicate<ItemStack> filter) {
		for (Slot slot : player.containerMenu.slots) {
			if (slot.container != player.getInventory() && filter.test(slot.getItem())) {
				return slot;
			}
		}

		return null;
	}

	private static int countPotions(LocalPlayer player) {
		int count = 0;

		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			count += isPotion(stack) ? stack.getCount() : 0;
		}

		return count;
	}

	/** The hotbar comes first. */
	private static int find(Inventory inventory, Predicate<ItemStack> filter) {
		for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); slot++) {
			if (filter.test(inventory.getItem(slot))) {
				return slot;
			}
		}

		return -1;
	}
}
