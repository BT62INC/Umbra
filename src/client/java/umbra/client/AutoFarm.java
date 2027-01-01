package umbra.client;

import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Made for enderman farms on servers with a /sell menu: hits the endermen under the crosshair, eats, sells the pearls with /sell when the
 * inventory is full, throws the enderman heads away behind the player and comes back.
 */
public final class AutoFarm {
	private static final String SELL_COMMAND = "sell";
	private static final String SELL_TITLE = "sell";
	/** How far the player steps back before throwing the heads. */
	private static final double STEP_BACK = 2.0;
	private static final double MAX_DRIFT = 1.0;
	private static final double MAX_DISTANCE = 6.0;
	private static final int WALK_TICKS = 80;
	private static final int SELL_TIMEOUT = 100;
	private static final int EAT_TIMEOUT = 100;
	private static final int HUNGRY = 14;
	private static final int FED = 18;
	private static final int LOW_FOOD = 8;
	/** Leaves out golden apples, chorus fruit, rotten flesh and raw food. */
	private static final int MIN_NUTRITION = 5;
	private static final int MIN_DURABILITY = 10;

	private enum Step { FIGHT, EAT, SELL_OPEN, SELL_MOVE, SELL_CHECK, BACK, THROW, RETURN }

	private static @Nullable LocalPlayer owner;
	private static @Nullable ClientLevel level;
	private static Vec3 home = Vec3.ZERO;
	private static float yaw;
	private static float pitch;
	private static Step step = Step.FIGHT;
	/** Ticks spent in the current step. */
	private static int time;
	/** Ticks left before the next action. */
	private static int delay;
	private static int cursor;
	private static int passes;
	private static int pearlsBefore;
	private static int foodBefore;
	private static int driftDelay;
	private static boolean warnedFood;
	private static boolean holdingUse;
	private static @Nullable Vec3 target;

	private AutoFarm() {
	}

	static void tick(Minecraft client) {
		target = null;
		LocalPlayer player = client.player;

		if (!Feature.AUTO_FARM.enabled()) {
			reset(client);
			return;
		}

		if (player == null || client.level == null || owner != null && (owner != player || level != client.level) || !player.isAlive()) {
			reset(client);
			Feature.AUTO_FARM.change(false);
			return;
		}

		// Someone at the keyboard: a menu pauses, moving stops.
		boolean selling = (step == Step.SELL_OPEN || step == Step.SELL_MOVE) && client.screen instanceof AbstractContainerScreen<?>;

		if (client.screen != null && !selling || Freecam.active()) {
			return;
		}

		boolean moving = client.screen == null && isMoving(client);

		if (owner == null) {
			if (!moving) {
				begin(client, player);
			}

			return;
		}

		if (moving) {
			stop(client, "moved");
		} else if (player.getHealth() <= player.getMaxHealth() / 2) {
			stop(client, "health");
		} else if (distance(player, home) > MAX_DISTANCE) {
			stop(client, "far");
		} else {
			time++;

			if (delay > 0) {
				delay--;
			} else {
				act(client, player);
			}
		}
	}

	private static void begin(Minecraft client, LocalPlayer player) {
		Feature.AUTO_ALCHEMY.change(false);
		Feature.AUTO_TRADE.change(false);
		owner = player;
		level = client.level;
		home = player.position();
		yaw = player.getYRot();
		pitch = player.getXRot();
		warnedFood = false;
		driftDelay = 0;
		go(Step.FIGHT);
	}

	private static void act(Minecraft client, LocalPlayer player) {
		switch (step) {
			case FIGHT -> fight(client, player);
			case EAT -> eat(client, player);
			case SELL_OPEN -> waitForShop(client, player);
			case SELL_MOVE -> movePearls(client, player);
			case SELL_CHECK -> {
				if (count(player, AutoFarm::isPearl) >= pearlsBefore) {
					stop(client, "sell");
				} else {
					go(count(player, AutoFarm::isHead) > 0 ? Step.BACK : Step.FIGHT);
				}
			}
			case BACK -> {
				double angle = Math.toRadians(yaw);

				if (walk(player, home.add(Math.sin(angle) * STEP_BACK, 0, -Math.cos(angle) * STEP_BACK))) {
					player.setYRot(yaw + 180);
					player.setXRot(0);
					go(Step.THROW);
					// The server must know about the turn first.
					delay = 5;
				}
			}
			case THROW -> throwHeads(client, player);
			case RETURN -> {
				if (walk(player, home)) {
					if (distance(player, home) > MAX_DRIFT * 1.5) {
						stop(client, "far");
					} else {
						go(Step.FIGHT);
					}
				}
			}
		}
	}

	private static void fight(Minecraft client, LocalPlayer player) {
		Inventory inventory = player.getInventory();

		if (inventory.getFreeSlot() < 0) {
			if (count(player, AutoFarm::isPearl) > 0) {
				pearlsBefore = count(player, AutoFarm::isPearl);
				player.connection.sendCommand(SELL_COMMAND);
				go(Step.SELL_OPEN);
			} else if (count(player, AutoFarm::isHead) > 0) {
				go(Step.BACK);
			} else {
				stop(client, "full");
			}

			return;
		}

		int food = count(player, AutoFarm::isFood);

		if (food > LOW_FOOD) {
			warnedFood = false;
		} else if (!warnedFood) {
			warnedFood = true;
			announce(client, Component.translatable("toast.umbra.farm.low_food"), Component.translatable("toast.umbra.farm.food_left", food));
		}

		if (player.getFoodData().getFoodLevel() <= HUNGRY) {
			go(Step.EAT);
			return;
		}

		int weapon = findHotbar(inventory, stack -> stack.is(ItemTags.SWORDS));

		if (weapon < 0) {
			stop(client, "sword");
			return;
		}

		if (inventory.getSelectedSlot() != weapon) {
			inventory.setSelectedSlot(weapon);
			delay = 2;
			return;
		}

		ItemStack sword = player.getMainHandItem();

		if (sword.isDamageableItem() && sword.getMaxDamage() - sword.getDamageValue() <= MIN_DURABILITY) {
			stop(client, "sword");
			return;
		}

		if (driftDelay > 0) {
			driftDelay--;
		} else if (distance(player, home) > MAX_DRIFT) {
			// Pushed by the endermen.
			driftDelay = 200;
			go(Step.RETURN);
			return;
		}

		if (client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof EnderMan enderman && enderman.isAlive()
				&& player.getAttackStrengthScale(0) >= 1) {
			client.gameMode.attack(player, enderman);
			player.swing(InteractionHand.MAIN_HAND);
		}
	}

	private static void eat(Minecraft client, LocalPlayer player) {
		Inventory inventory = player.getInventory();
		int level = player.getFoodData().getFoodLevel();

		if (level >= FED) {
			hold(client, false);
			go(Step.FIGHT);
			return;
		}

		if (time == 1 || level > foodBefore) {
			foodBefore = level;
			time = 1;
		}

		if (time > EAT_TIMEOUT) {
			stop(client, "food");
			return;
		}

		if (!isFood(player.getMainHandItem())) {
			hold(client, false);
			int hotbar = findHotbar(inventory, AutoFarm::isFood);

			if (hotbar < 0) {
				int stored = find(inventory, AutoFarm::isFood);

				if (stored < 0) {
					stop(client, "food");
					return;
				}

				// Slots 9 to 35 have the same number in the menu.
				hotbar = findHotbar(inventory, stack -> !stack.is(ItemTags.SWORDS));

				if (hotbar < 0) {
					stop(client, "food");
					return;
				}

				client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, stored, hotbar, ClickType.SWAP, player);
			}

			inventory.setSelectedSlot(hotbar);
			delay = 3;
			return;
		}

		hold(client, true);
	}

	private static void waitForShop(Minecraft client, LocalPlayer player) {
		if (client.screen instanceof AbstractContainerScreen<?> screen && player.containerMenu != player.inventoryMenu) {
			if (!screen.getTitle().getString().toLowerCase(java.util.Locale.ROOT).contains(SELL_TITLE)) {
				stop(client, "sell");
				return;
			}

			go(Step.SELL_MOVE);
			cursor = 0;
			passes = 0;
			// Lets the content arrive.
			delay = 8;
		} else if (time > SELL_TIMEOUT) {
			stop(client, "sell");
		}
	}

	/** Only the pearls: never the sword, the food or anything else. */
	private static void movePearls(Minecraft client, LocalPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;

		if (menu == player.inventoryMenu || client.screen == null) {
			// Closed by the player or the server, which sells what was already in.
			go(Step.SELL_CHECK);
			delay = 30;
			return;
		}

		while (cursor < menu.slots.size()) {
			Slot slot = menu.slots.get(cursor++);

			if (slot.container == player.getInventory() && isPearl(slot.getItem())) {
				client.gameMode.handleInventoryMouseClick(menu.containerId, slot.index, 0, ClickType.QUICK_MOVE, player);
				delay = 2;
				return;
			}
		}

		if (++passes < 2) {
			cursor = 0;
			delay = 5;
			return;
		}

		player.closeContainer();
		go(Step.SELL_CHECK);
		delay = 30;
	}

	private static void throwHeads(Minecraft client, LocalPlayer player) {
		if (player.containerMenu == player.inventoryMenu && time < 200) {
			for (Slot slot : player.inventoryMenu.slots) {
				if (slot.container == player.getInventory() && isHead(slot.getItem())) {
					client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, slot.index, 1, ClickType.THROW, player);
					delay = 3;
					return;
				}
			}
		}

		player.setYRot(yaw);
		player.setXRot(pitch);
		go(Step.RETURN);
		delay = 5;
	}

	/** Returns whether it is over: arrived, or blocked. */
	private static boolean walk(LocalPlayer player, Vec3 to) {
		if (distance(player, to) < 0.25 || time > WALK_TICKS) {
			return true;
		}

		target = to;
		return false;
	}

	/** The keys to press instead of the player's, or null. Always sneaking, so as not to fall off an edge. */
	public static @Nullable Input walkInput() {
		return target == null || owner == null ? null : keysTowards(owner, target, true);
	}

	static Input keysTowards(LocalPlayer player, Vec3 to, boolean sneak) {
		double x = to.x - player.getX();
		double z = to.z - player.getZ();
		double angle = Math.toRadians(player.getYRot());
		double forward = -x * Math.sin(angle) + z * Math.cos(angle);
		double left = x * Math.cos(angle) + z * Math.sin(angle);
		return new Input(forward > 0.1, forward < -0.1, left > 0.1, left < -0.1, false, sneak, false);
	}

	/** Same convention as the game: left, then forward. */
	public static Vec2 moveVector(Input input) {
		return new Vec2((input.left() ? 1 : 0) - (input.right() ? 1 : 0), (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0)).normalized();
	}

	private static void go(Step next) {
		step = next;
		time = 0;
		delay = 0;
	}

	private static void stop(Minecraft client, String reason) {
		reset(client);
		Feature.AUTO_FARM.change(false);
		announce(client, Component.translatable("toast.umbra.farm.stopped"), Component.translatable("toast.umbra.farm." + reason));
	}

	private static void reset(Minecraft client) {
		if (owner != null) {
			hold(client, false);
			owner = null;
			level = null;
			go(Step.FIGHT);
		}
	}

	private static void announce(Minecraft client, Component title, Component text) {
		client.getToastManager().addToast(new UmbraToast(new Object(), title, 0xFFFF5555, text, Feature.AUTO_FARM.icon(), 6000));
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.8F));
	}

	private static void hold(Minecraft client, boolean down) {
		KeyMapping use = client.options.keyUse;

		// In "toggle" mode, pressing the key is what changes its state.
		if ((down || holdingUse) && use.isDown() != down) {
			use.setDown(client.options.toggleUse().get() || down);
		}

		holdingUse = down;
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

	private static boolean isPearl(ItemStack stack) {
		return stack.is(Items.ENDER_PEARL);
	}

	private static boolean isHead(ItemStack stack) {
		return stack.is(Items.PLAYER_HEAD) && stack.getHoverName().getString().toLowerCase(java.util.Locale.ROOT).contains("enderman");
	}

	/** Never the last one: its slot could receive a pearl, that the key held to eat would throw. */
	private static boolean isFood(ItemStack stack) {
		FoodProperties food = stack.get(DataComponents.FOOD);
		return food != null && food.nutrition() >= MIN_NUTRITION && stack.getCount() > 1;
	}

	private static int count(LocalPlayer player, Predicate<ItemStack> filter) {
		int count = 0;

		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (filter.test(stack)) {
				count += stack.getCount();
			}
		}

		return count;
	}

	private static int findHotbar(Inventory inventory, Predicate<ItemStack> filter) {
		int slot = find(inventory, filter);
		return slot < Inventory.getSelectionSize() ? slot : -1;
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
