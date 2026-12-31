package umbra.client;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;

import umbra.client.mixin.RecipeBookComponentAccessor;

/** The game releases every key when a screen opens: reads the keyboard directly to keep the player moving. */
final class HeldKeys {
	private HeldKeys() {
	}

	/** Inventory Move, before the player's own tick. */
	static void tick(Minecraft client) {
		if (Feature.INVENTORY_MOVE.enabled() && client.player != null && client.screen instanceof AbstractContainerScreen<?>) {
			updateMovement(client, !isTyping(client.screen));
		}
	}

	/** Sneaking is left out: in an inventory, Shift moves items. */
	static void updateMovement(Minecraft client, boolean allowed) {
		for (KeyMapping key : new KeyMapping[] {client.options.keyUp, client.options.keyDown, client.options.keyLeft,
				client.options.keyRight, client.options.keyJump}) {
			key.setDown(allowed && isHeld(client, key));
		}

		// In "toggle" mode, this would switch sprinting on and off every tick.
		if (!client.options.toggleSprint().get()) {
			client.options.keySprint.setDown(allowed && isHeld(client, client.options.keySprint));
		}
	}

	static boolean isHeld(Minecraft client, KeyMapping mapping) {
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);

		return switch (key.getType()) {
			case KEYSYM -> key.getValue() != InputConstants.UNKNOWN.getValue() && InputConstants.isKeyDown(client.getWindow(), key.getValue());
			case MOUSE -> GLFW.glfwGetMouseButton(client.getWindow().handle(), key.getValue()) == GLFW.GLFW_PRESS;
			default -> false;
		};
	}

	/** Creative search, anvil name, recipe book search: letters must not move the player. */
	private static boolean isTyping(Screen screen) {
		for (GuiEventListener child : screen.children()) {
			if (child instanceof EditBox box && box.canConsumeInput()) {
				return true;
			}

			if (child instanceof RecipeBookComponent<?> book && book.isVisible()) {
				EditBox search = ((RecipeBookComponentAccessor) book).umbra$searchBox();

				if (search != null && search.canConsumeInput()) {
					return true;
				}
			}
		}

		return false;
	}
}
