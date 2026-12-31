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
	PLAYERS("players", () -> Items.COMPASS),
	HOSTILE_MOBS("hostile_mobs", () -> Items.ZOMBIE_HEAD),
	FRIENDLY_MOBS("friendly_mobs", () -> Items.WHEAT),
	/** On by default: switching it off hides tracker labels, and the names the game shows above players. */
	NAMES("names", () -> Items.NAME_TAG),
	FREECAM("freecam", () -> Items.ENDER_EYE),
	INVENTORY_MOVE("inventory_move", () -> Items.LEATHER_BOOTS);

	private static final EnumSet<Feature> ENABLED = EnumSet.of(NAMES);

	private final String id;
	private final Supplier<ItemLike> icon;

	Feature(String id, Supplier<ItemLike> icon) {
		this.id = id;
		this.icon = icon;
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
			case PLAYERS, HOSTILE_MOBS, FRIENDLY_MOBS, NAMES, MINECARTS, INVENTORY_MOVE -> { }
			default -> HighlightTracker.INSTANCE.onLayersChanged();
		}

		// Seen from inside a block or through removed ones, the game would wrongly skip hidden chunks.
		client.smartCull = !XRAY.enabled() && !FREECAM.enabled();
		UmbraToast.show(client.getToastManager(), this);
	}
}
