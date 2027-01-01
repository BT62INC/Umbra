package umbra.client;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/** Sub-menus of the radial menu. */
public enum Category {
	CAVES("caves", () -> Items.POINTED_DRIPSTONE, Feature.CAVES, Feature.SCULK, Feature.SCULK_BLOCKS, Feature.WARDEN_BUBBLE),
	WORLD("world", () -> Items.GRASS_BLOCK, Feature.SPAWN_ZONES, Feature.SPAWNERS, Feature.PORTALS, Feature.CROPS, Feature.BLOCK_SEARCH,
			Feature.BASE_FINDER, Feature.BEACONS),
	LOOT("loot", () -> Items.CHEST, Feature.XRAY, Feature.CHESTS, Feature.BARRELS, Feature.MINECARTS, Feature.GROUND_ITEMS, Feature.AUTO_VAULT),
	TRACKER("tracker", () -> Items.PLAYER_HEAD, Feature.PLAYERS, Feature.FAR_PLAYERS, Feature.HOSTILE_MOBS, Feature.FRIENDLY_MOBS,
			Feature.NAMES, Feature.INVISIBLES),
	ALERTS("alerts", () -> Items.BELL, Feature.TARGETING, Feature.CREEPER_ALERT, Feature.EXPLOSIONS, Feature.PLAYER_ALERT),
	STORAGE("storage", () -> Items.SHULKER_BOX, Feature.CONTAINER_INFO, Feature.AUTO_OPEN, Feature.SHULKER_INFO, Feature.ENDER_CHEST_INFO),
	INFO("info", () -> Items.SPYGLASS, Feature.VILLAGER_INFO, Feature.ENTITY_HEALTH, Feature.HORSE_INFO, Feature.GEAR_INFO),
	MISC("misc", () -> Items.ENDER_EYE, Feature.FREECAM, Feature.INVENTORY_MOVE, Feature.FULLBRIGHT, Feature.NO_DARKNESS, Feature.CLEAR_VIEW, Feature.TRAIL, Feature.AUTO_FARM, Feature.AUTO_ALCHEMY, Feature.AUTO_TRADE);

	private final String id;
	private final Supplier<ItemLike> icon;
	private final List<Feature> features;

	Category(String id, Supplier<ItemLike> icon, Feature... features) {
		this.id = id;
		this.icon = icon;
		this.features = List.of(features);
	}

	public List<Feature> features() {
		return features;
	}

	Component label() {
		return Component.translatable("category.umbra." + id);
	}

	ItemStack icon() {
		return new ItemStack(icon.get());
	}

	/** Options that are on by default do not make the category "in use". */
	boolean inUse() {
		return features.stream().anyMatch(feature -> !feature.onByDefault() && feature.enabled());
	}
}
