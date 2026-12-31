package umbra.client;

import java.util.EnumSet;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

/** Everything that can be switched on in the radial menu. */
public enum Feature {
	SCULK("sculk", () -> Items.SCULK),
	SCULK_BLOCKS("sculk_blocks", () -> Items.SCULK_SHRIEKER),
	CAVES("caves", () -> Items.POINTED_DRIPSTONE),
	XRAY("xray", () -> Items.DIAMOND_ORE),
	CHESTS("chests", () -> Items.CHEST),
	BARRELS("barrels", () -> Items.BARREL),
	MINECARTS("minecarts", () -> Items.CHEST_MINECART),
	GROUND_ITEMS("ground_items", () -> Items.DIAMOND),
	PLAYERS("players", () -> Items.COMPASS),
	HOSTILE_MOBS("hostile_mobs", () -> Items.ZOMBIE_HEAD),
	FRIENDLY_MOBS("friendly_mobs", () -> Items.WHEAT),
	/** On by default: switching it off hides tracker labels, and the names the game shows above players. */
	NAMES("names", () -> Items.NAME_TAG),
	/** What is in the storage under the crosshair. */
	CONTAINER_INFO("container_info", () -> Items.CHEST),
	/** Content of shulker boxes in their tooltip, in any inventory. On by default. */
	SHULKER_INFO("shulker_info", () -> Items.SHULKER_BOX),
	/** On by default, but only acts while CONTAINER_INFO is on. */
	AUTO_OPEN("auto_open", () -> Items.TRIPWIRE_HOOK),
	VILLAGER_INFO("villager_info", () -> Items.EMERALD),
	ENTITY_HEALTH("entity_health", () -> Items.GOLDEN_APPLE),
	FREECAM("freecam", () -> Items.ENDER_EYE),
	INVENTORY_MOVE("inventory_move", () -> Items.LEATHER_BOOTS),
	FULLBRIGHT("fullbright", () -> Items.GLOWSTONE),
	/** Hides the darkness effect of wardens and sculk shriekers. */
	NO_DARKNESS("no_darkness", () -> Items.ECHO_SHARD);

	private static final EnumSet<Feature> ENABLED = EnumSet.of(NAMES, AUTO_OPEN, SHULKER_INFO);

	private final String id;
	private final Supplier<ItemLike> icon;

	Feature(String id, Supplier<ItemLike> icon) {
		this.id = id;
		this.icon = icon;
	}

	boolean onByDefault() {
		return this == NAMES || this == AUTO_OPEN || this == SHULKER_INFO;
	}

	public Component label() {
		return Component.translatable("feature.umbra." + id);
	}

	ItemStack icon() {
		return new ItemStack(icon.get());
	}

	public boolean enabled() {
		return ENABLED.contains(this);
	}

	public void toggle() {
		set(!enabled());
	}

	public void set(boolean on) {
		Minecraft client = Minecraft.getInstance();

		if (on == enabled() || client.player == null) {
			return;
		}

		if (on) {
			ENABLED.add(this);
		} else {
			ENABLED.remove(this);
		}

		switch (this) {
			case XRAY -> XRay.setActive(on);
			case FREECAM -> Freecam.setActive(on);
			case CAVES, SCULK, SCULK_BLOCKS, CHESTS, BARRELS -> HighlightTracker.INSTANCE.onLayersChanged();
			default -> { }
		}

		// Seen from inside a block or through removed ones, the game would wrongly skip hidden chunks.
		client.smartCull = !XRAY.enabled() && !FREECAM.enabled();
		UmbraToast.show(client.getToastManager(), this);
	}
}
