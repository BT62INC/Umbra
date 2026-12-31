package umbra.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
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

				if (root != null && root.has("xray_hidden")) {
					root.getAsJsonArray("xray_hidden").forEach(id -> XRay.HIDDEN_GROUPS.add(id.getAsString()));
				}
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Could not read {}, using defaults: {}", FILE, e.toString());
			}
		}

		Feature.applyLoaded();
	}

	static void save() {
		JsonObject options = new JsonObject();

		for (Feature feature : Feature.values()) {
			if (feature.isSaved()) {
				options.addProperty(feature.id(), feature.enabled());
			}
		}

		JsonArray hidden = new JsonArray();
		XRay.HIDDEN_GROUPS.forEach(hidden::add);
		JsonObject root = new JsonObject();
		root.add("options", options);
		root.add("xray_hidden", hidden);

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

	/** Back to how the mod is when just installed. */
	static void reset() {
		XRay.HIDDEN_GROUPS.clear();
		Feature.resetAll();
		XRay.refresh();
		ItemSearch.setQuery("");
		save();
		Minecraft.getInstance().getToastManager().addToast(new UmbraToast(Settings.class, Component.literal("Umbra"), 0xFFFFFF55,
				Component.translatable("toast.umbra.reset"), new ItemStack(Items.TNT), 2500));
	}
}
