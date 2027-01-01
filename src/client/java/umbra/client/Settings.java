package umbra.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.fabricmc.loader.api.FabricLoader;

/** Keeps the player's choices in config/umbra.json. Options missing from the file keep their default. */
final class Settings {
	private static final Logger LOGGER = LoggerFactory.getLogger(UmbraClient.MOD_ID);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("umbra.json");
	private static boolean loaded;

	private Settings() {
	}

	/** On the first tick, once the game is ready. */
	static void loadOnce() {
		if (loaded) {
			return;
		}

		loaded = true;

		if (Files.exists(FILE)) {
			try {
				JsonObject root = GSON.fromJson(Files.readString(FILE), JsonObject.class);

				if (root != null && root.has("options")) {
					JsonObject options = root.getAsJsonObject("options");

					for (Feature feature : Feature.values()) {
						JsonElement value = options.get(feature.id());

						if (value != null && feature.isSaved()) {
							feature.load(value.getAsBoolean());
						}
					}
				}

				if (root != null) {
					readIds(root, "xray_hidden", XRay.HIDDEN_GROUPS::add);
					// Unknown ids, of a mod that was removed for instance, are ignored.
					readIds(root, "tracked_mobs", id -> BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(id)).ifPresent(Filters.MOBS::add));
					readIds(root, "ground_items", id -> BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(id)).ifPresent(Filters.ITEMS::add));
					readIds(root, "searched_blocks", id -> BuiltInRegistries.BLOCK.getOptional(Identifier.tryParse(id)).ifPresent(Filters.BLOCKS::add));
					readIds(root, "friends", Filters.FRIENDS::add);
					readIds(root, "tracked_players", Filters.PLAYERS::add);

					if (root.has("except_players")) {
						Filters.exceptPlayers = root.get("except_players").getAsBoolean();
					}

					readIds(root, "favorites", id -> Arrays.stream(Feature.values()).filter(feature -> feature.id().equals(id)).forEach(Feature.FAVORITES::add));

					if (root.has("language")) {
						UmbraLanguage.choose(root.get("language").getAsString());
					}

					if (root.has("base_structures")) {
						BaseFinder.structures = root.get("base_structures").getAsBoolean();
					}

					if (root.has("base_sensitivity")) {
						BaseFinder.sensitivity = BaseFinder.Sensitivity.valueOf(root.get("base_sensitivity").getAsString());
					}
				}

				if (root != null && root.has("colors")) {
					JsonObject colors = root.getAsJsonObject("colors");

					for (Palette color : Palette.values()) {
						Integer rgb = colors.has(color.id()) ? Palette.parse(colors.get(color.id()).getAsString()) : null;

						if (rgb != null) {
							color.load(rgb);
						}
					}
				}

				if (root != null && root.has("distances")) {
					JsonObject distances = root.getAsJsonObject("distances");

					for (Distance distance : Distance.values()) {
						if (distances.has(distance.id())) {
							distance.set(distances.get(distance.id()).getAsInt());
						}
					}
				}
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Could not read {}, using defaults: {}", FILE, e.toString());
			}
		}

		Filters.updateSearchedBlocks();
		Feature.applyLoaded();
	}

	private static void readIds(JsonObject root, String name, Consumer<String> action) {
		if (root.has(name)) {
			root.getAsJsonArray(name).forEach(id -> action.accept(id.getAsString()));
		}
	}

	private static JsonArray array(Stream<String> ids) {
		JsonArray array = new JsonArray();
		ids.sorted().forEach(array::add);
		return array;
	}

	static void save() {
		JsonObject options = new JsonObject();

		for (Feature feature : Feature.values()) {
			if (feature.isSaved()) {
				options.addProperty(feature.id(), feature.enabled());
			}
		}

		JsonObject colors = new JsonObject();

		for (Palette color : Palette.values()) {
			if (!color.isDefault()) {
				colors.addProperty(color.id(), color.hex());
			}
		}

		JsonObject distances = new JsonObject();

		for (Distance distance : Distance.values()) {
			distances.addProperty(distance.id(), distance.value());
		}

		JsonObject root = new JsonObject();
		root.add("options", options);
		root.add("xray_hidden", array(XRay.HIDDEN_GROUPS.stream()));
		root.add("tracked_mobs", array(Filters.MOBS.stream().map(type -> BuiltInRegistries.ENTITY_TYPE.getKey(type).toString())));
		root.add("ground_items", array(Filters.ITEMS.stream().map(item -> BuiltInRegistries.ITEM.getKey(item).toString())));
		root.add("searched_blocks", array(Filters.BLOCKS.stream().map(block -> BuiltInRegistries.BLOCK.getKey(block).toString())));
		// Not sorted: their order is the one of the ring.
		JsonArray favorites = new JsonArray();
		Feature.FAVORITES.forEach(feature -> favorites.add(feature.id()));
		root.add("favorites", favorites);
		root.add("friends", array(Filters.FRIENDS.stream()));
		root.add("tracked_players", array(Filters.PLAYERS.stream()));
		root.addProperty("except_players", Filters.exceptPlayers);
		root.addProperty("language", UmbraLanguage.chosen());
		root.addProperty("base_structures", BaseFinder.structures);
		root.addProperty("base_sensitivity", BaseFinder.sensitivity.name());
		root.add("colors", colors);
		root.add("distances", distances);

		try {
			Files.createDirectories(FILE.getParent());
			// Written aside first: a crash cannot leave half a file.
			Path temporary = FILE.resolveSibling("umbra.json.tmp");
			Files.writeString(temporary, GSON.toJson(root));
			Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.warn("Could not save {}: {}", FILE, e.toString());
		}
	}

	/** Back to how the mod is when just installed, except for the list of bases. */
	static void reset() {
		XRay.HIDDEN_GROUPS.clear();
		Filters.MOBS.clear();
		Filters.ITEMS.clear();
		Filters.BLOCKS.clear();
		Filters.FRIENDS.clear();
		Filters.PLAYERS.clear();
		Filters.exceptPlayers = false;
		Feature.FAVORITES.clear();
		UmbraLanguage.choose(UmbraLanguage.AUTO);
		BaseFinder.structures = true;
		BaseFinder.sensitivity = BaseFinder.Sensitivity.NORMAL;
		Filters.updateSearchedBlocks();

		for (Palette color : Palette.values()) {
			color.load(color.defaultRgb());
		}

		for (Distance distance : Distance.values()) {
			distance.reset();
		}

		Feature.resetAll();
		// The option for searched blocks may have been on all along.
		HighlightTracker.INSTANCE.onLayersChanged();
		XRay.refresh();
		ItemSearch.setQuery("");
		PlayerSearch.setQuery("");
		save();
		Minecraft.getInstance().getToastManager().addToast(new UmbraToast(Settings.class, Component.literal("Umbra"), 0xFFFFFF55,
				Component.translatable("toast.umbra.reset"), new ItemStack(Items.TNT), 2500));
	}
}
