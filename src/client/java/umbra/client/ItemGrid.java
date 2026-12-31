package umbra.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.TooltipDisplay;

/** Items drawn as in a chest, in the look panel and in the tooltip of shulker boxes. */
public final class ItemGrid {
	static final int SLOT = 18;
	private static final int SHULKER_SLOTS = 27;

	private ItemGrid() {
	}

	private static int columns(int slots) {
		return slots == 9 ? 3 : Math.min(9, slots);
	}

	static int width(int slots) {
		return columns(slots) * SLOT;
	}

	static int height(int slots) {
		return (slots + columns(slots) - 1) / columns(slots) * SLOT;
	}

	static void render(GuiGraphics graphics, Font font, List<ItemStack> items, int left, int top) {
		int columns = columns(items.size());

		for (int slot = 0; slot < items.size(); slot++) {
			int x = left + slot % columns * SLOT;
			int y = top + slot / columns * SLOT;
			graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0x30FFFFFF);
			graphics.renderItem(items.get(slot), x, y);
			graphics.renderItemDecorations(font, items.get(slot), x, y);
		}
	}

	/** Content of a shulker box (or any storage item) for its tooltip, or null to leave the tooltip alone. */
	public static @Nullable TooltipComponent tooltip(ItemStack stack) {
		if (Feature.ENDER_CHEST_INFO.enabled() && stack.is(Items.ENDER_CHEST)) {
			List<ItemStack> known = EnderChestMemory.items();
			return known == null ? null : padded(known);
		}

		if (!Feature.SHULKER_INFO.enabled()) {
			return null;
		}

		ItemContainerContents contents = stack.get(DataComponents.CONTAINER);

		if (contents == null || !contents.nonEmptyItems().iterator().hasNext()
				|| !stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT).shows(DataComponents.CONTAINER)) {
			return null;
		}

		return padded(contents.stream().toList());
	}

	/** Completed with empty slots, as many as in a shulker box at least. */
	private static Tooltip padded(List<ItemStack> content) {
		List<ItemStack> items = new ArrayList<>(content);

		while (items.size() < SHULKER_SLOTS || items.size() % 9 != 0) {
			items.add(ItemStack.EMPTY);
		}

		return new Tooltip(items);
	}

	record Tooltip(List<ItemStack> items) implements TooltipComponent, ClientTooltipComponent {
		@Override
		public int getWidth(Font font) {
			return width(items.size());
		}

		@Override
		public int getHeight(Font font) {
			return height(items.size()) + 2;
		}

		@Override
		public void renderImage(Font font, int x, int y, int width, int height, GuiGraphics graphics) {
			render(graphics, font, items, x, y);
		}
	}
}
