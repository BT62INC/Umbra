package umbra.client;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Mobs followed by the tracker and items shown on the ground. As long as nothing is chosen, everything is shown. */
final class Filters {
	static final Set<EntityType<?>> MOBS = Collections.newSetFromMap(new IdentityHashMap<>());
	static final Set<Item> ITEMS = Collections.newSetFromMap(new IdentityHashMap<>());

	/** One click for what is usually worth picking up. */
	static final Item[] VALUABLES = {Items.DIAMOND, Items.DIAMOND_BLOCK, Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE,
			Items.DIAMOND_SHOVEL, Items.DIAMOND_HOE, Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
			Items.ANCIENT_DEBRIS, Items.NETHERITE_SCRAP, Items.NETHERITE_INGOT, Items.NETHERITE_BLOCK, Items.NETHERITE_SWORD, Items.NETHERITE_PICKAXE,
			Items.NETHERITE_AXE, Items.NETHERITE_SHOVEL, Items.NETHERITE_HOE, Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE,
			Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, Items.EMERALD, Items.EMERALD_BLOCK,
			Items.ELYTRA, Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_APPLE, Items.ENCHANTED_BOOK, Items.NETHER_STAR,
			Items.BEACON, Items.TRIDENT, Items.MACE, Items.HEAVY_CORE, Items.SHULKER_BOX, Items.SHULKER_SHELL, Items.DRAGON_EGG,
			Items.EXPERIENCE_BOTTLE, Items.ENDER_PEARL};

	private Filters() {
	}

	static boolean shows(EntityType<?> type) {
		return MOBS.isEmpty() || MOBS.contains(type);
	}

	static boolean shows(Item item) {
		return ITEMS.isEmpty() || ITEMS.contains(item);
	}

	/** Chosen becomes not chosen, and the other way round. */
	static <T> void toggle(Set<T> chosen, T value) {
		if (!chosen.remove(value)) {
			chosen.add(value);
		}

		Settings.save();
	}
}
