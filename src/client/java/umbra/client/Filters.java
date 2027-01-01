package umbra.client;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** Mobs followed by the tracker, items shown on the ground and blocks searched. For the first two, as long as nothing is chosen, everything is shown. */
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

	/** Unlike the others, nothing chosen means that nothing is shown. Only for the render thread, see {@link #searchedBlocks()}. */
	static final Set<Block> BLOCKS = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Names of players who are never announced. */
	static final Set<String> FRIENDS = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
	/** Names of the players followed by the tracker, or of those it leaves out. Nothing chosen: everyone. */
	static final Set<String> PLAYERS = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
	static boolean exceptPlayers;
	private static volatile Set<Block> searchedBlocks = Set.of();

	private Filters() {
	}

	/** Chosen blocks and their variants with the same item (torches on a wall...). Never modified, for the worker thread. */
	static Set<Block> searchedBlocks() {
		return searchedBlocks;
	}

	static void updateSearchedBlocks() {
		Set<Block> blocks = Collections.newSetFromMap(new IdentityHashMap<>());

		if (!BLOCKS.isEmpty()) {
			Set<Item> items = Collections.newSetFromMap(new IdentityHashMap<>());
			BLOCKS.forEach(block -> items.add(block.asItem()));
			BuiltInRegistries.BLOCK.stream().filter(block -> items.contains(block.asItem())).forEach(blocks::add);
		}

		searchedBlocks = blocks;
	}

	static boolean shows(EntityType<?> type) {
		return MOBS.isEmpty() || MOBS.contains(type);
	}

	static boolean shows(Item item) {
		return ITEMS.isEmpty() || ITEMS.contains(item);
	}

	static boolean showsPlayer(String name) {
		return PLAYERS.isEmpty() || PLAYERS.contains(name) != exceptPlayers;
	}

	/** Chosen becomes not chosen, and the other way round. */
	static <T> void toggle(Set<T> chosen, T value) {
		if (!chosen.remove(value)) {
			chosen.add(value);
		}
	}
}
