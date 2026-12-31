package umbra.client;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/** Sub-menus of the radial menu. */
public enum Category {
	CAVES("caves", () -> Items.POINTED_DRIPSTONE, Feature.CAVES, Feature.SCULK, Feature.SCULK_BLOCKS),
	LOOT("loot", () -> Items.CHEST, Feature.XRAY, Feature.CHESTS, Feature.BARRELS, Feature.MINECARTS),
	TRACKER("tracker", () -> Items.PLAYER_HEAD, Feature.PLAYERS, Feature.HOSTILE_MOBS, Feature.FRIENDLY_MOBS, Feature.NAMES),
	MOVEMENT("movement", () -> Items.ENDER_EYE, Feature.FREECAM, Feature.INVENTORY_MOVE);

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

	/** Names are shown by default, which does not make the category "in use". */
	boolean inUse() {
		return features.stream().anyMatch(feature -> feature != Feature.NAMES && feature.enabled());
	}
}
