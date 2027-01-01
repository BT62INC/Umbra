package umbra.client;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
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
	WARDEN_BUBBLE("warden_bubble", () -> Items.SCULK_SENSOR),
	SPAWN_ZONES("spawn_zones", () -> Items.TORCH),
	SPAWNERS("spawners", () -> Items.SPAWNER),
	PORTALS("portals", () -> Items.OBSIDIAN),
	CROPS("crops", () -> Items.CARROT),
	BEACONS("beacons", () -> Items.BEACON),
	/** On by default: nothing is shown until blocks are chosen in the panel. */
	BLOCK_SEARCH("block_search", () -> Items.AMETHYST_CLUSTER),
	BASE_FINDER("base_finder", () -> Items.ELYTRA),
	XRAY("xray", () -> Items.DIAMOND_ORE),
	CHESTS("chests", () -> Items.CHEST),
	BARRELS("barrels", () -> Items.BARREL),
	MINECARTS("minecarts", () -> Items.CHEST_MINECART),
	GROUND_ITEMS("ground_items", () -> Items.DIAMOND),
	/** Experimental, see {@link AutoVault}. */
	AUTO_VAULT("auto_vault", () -> Items.HEAVY_CORE),
	PLAYERS("players", () -> Items.COMPASS),
	/** See {@link FarPlayers}. */
	FAR_PLAYERS("far_players", () -> Items.RECOVERY_COMPASS),
	HOSTILE_MOBS("hostile_mobs", () -> Items.ZOMBIE_HEAD),
	FRIENDLY_MOBS("friendly_mobs", () -> Items.WHEAT),
	/** On by default: switching it off hides tracker labels, and the names the game shows above players. */
	NAMES("names", () -> Items.NAME_TAG),
	/** Draws invisible players and mobs see-through. */
	INVISIBLES("invisibles", () -> Items.GLASS),
	EXPLOSIONS("explosions", () -> Items.TNT),
	/** Sound and message when a player who is not a friend comes close. */
	PLAYER_ALERT("player_alert", () -> Items.BELL),
	/** Another colour for the mobs that are after the player. */
	TARGETING("targeting", () -> Items.TARGET),
	CREEPER_ALERT("creeper_alert", () -> Items.CREEPER_HEAD),
	/** What is in the storage under the crosshair. */
	CONTAINER_INFO("container_info", () -> Items.CHEST),
	/** Content of shulker boxes in their tooltip, in any inventory. On by default. */
	SHULKER_INFO("shulker_info", () -> Items.SHULKER_BOX),
	/** Content of the ender chest in its tooltip. On by default. */
	ENDER_CHEST_INFO("ender_chest_info", () -> Items.ENDER_CHEST),
	/** On by default, but only acts while CONTAINER_INFO is on. */
	AUTO_OPEN("auto_open", () -> Items.TRIPWIRE_HOOK),
	VILLAGER_INFO("villager_info", () -> Items.EMERALD),
	ENTITY_HEALTH("entity_health", () -> Items.GOLDEN_APPLE),
	HORSE_INFO("horse_info", () -> Items.SADDLE),
	GEAR_INFO("gear_info", () -> Items.DIAMOND_CHESTPLATE),
	FREECAM("freecam", () -> Items.ENDER_EYE),
	INVENTORY_MOVE("inventory_move", () -> Items.LEATHER_BOOTS),
	FULLBRIGHT("fullbright", () -> Items.GLOWSTONE),
	/** Hides the darkness effect of wardens and sculk shriekers. */
	NO_DARKNESS("no_darkness", () -> Items.ECHO_SHARD),
	/** No fog, blindness, flames or pumpkin. Leaves darkness to NO_DARKNESS and light to FULLBRIGHT. */
	CLEAR_VIEW("clear_view", () -> Items.CARVED_PUMPKIN),
	TRAIL("trail", () -> Items.STRING),
	/** See {@link AutoFarm}. */
	AUTO_FARM("auto_farm", () -> Items.ENDER_PEARL),
	/** See {@link AutoAlchemy}. */
	AUTO_ALCHEMY("auto_alchemy", () -> Items.BREWING_STAND),
	/** See {@link AutoTrade}. */
	AUTO_TRADE("auto_trade", () -> Items.EMERALD_BLOCK);

	private static final EnumSet<Feature> DEFAULTS = EnumSet.of(NAMES, AUTO_OPEN, SHULKER_INFO, ENDER_CHEST_INFO, BLOCK_SEARCH);
	private static final EnumSet<Feature> ENABLED = EnumSet.copyOf(DEFAULTS);

	static final int MAX_FAVORITES = 10;
	/** In the order they were chosen. */
	static final Set<Feature> FAVORITES = new LinkedHashSet<>();

	private final String id;
	private final Supplier<ItemLike> icon;

	Feature(String id, Supplier<ItemLike> icon) {
		this.id = id;
		this.icon = icon;
	}

	String id() {
		return id;
	}

	public boolean onByDefault() {
		return DEFAULTS.contains(this);
	}

	public Component label() {
		return Component.translatable("feature.umbra." + id);
	}

	/** Does nothing when there is no more room in the ring. */
	void toggleFavorite() {
		if (FAVORITES.remove(this) || FAVORITES.size() < MAX_FAVORITES && FAVORITES.add(this)) {
			Settings.save();
		}
	}

	/** One sentence. */
	Component description() {
		return Component.translatable("feature.umbra." + id + ".info");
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

	/** What the player asks for: applied, saved and announced. */
	public void set(boolean on) {
		Minecraft client = Minecraft.getInstance();

		if (on == enabled() || client.player == null) {
			return;
		}

		change(on);
		Settings.save();
		UmbraToast.show(client.getToastManager(), this);
	}

	/** About one moment: these do not come back with the game. */
	boolean isSaved() {
		return this != FREECAM && this != AUTO_FARM && this != AUTO_ALCHEMY && this != AUTO_TRADE;
	}

	/** Without any effect until {@link #applyLoaded()}. */
	void load(boolean on) {
		if (on) {
			ENABLED.add(this);
		} else {
			ENABLED.remove(this);
		}
	}

	static void applyLoaded() {
		if (XRAY.enabled()) {
			XRay.setActive(true);
		}

		HighlightTracker.INSTANCE.onLayersChanged();
		updateCulling();
	}

	static void resetAll() {
		for (Feature feature : values()) {
			feature.change(feature.onByDefault());
		}
	}

	void change(boolean on) {
		if (on == enabled()) {
			return;
		}

		load(on);

		switch (this) {
			case XRAY -> XRay.setActive(on);
			case FREECAM -> Freecam.setActive(on);
			case CAVES, SCULK, SCULK_BLOCKS, CHESTS, BARRELS, SPAWNERS, PORTALS, CROPS, BLOCK_SEARCH -> HighlightTracker.INSTANCE.onLayersChanged();
			default -> { }
		}

		updateCulling();
	}

	/** Seen from inside a block or through removed ones, the game would wrongly skip hidden chunks. */
	private static void updateCulling() {
		Minecraft.getInstance().smartCull = !XRAY.enabled() && !FREECAM.enabled();
	}
}
