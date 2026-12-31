package umbra.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.loader.api.FabricLoader;

/** Places found by the base finder, for each world and server, in config/umbra-bases.json. Nothing leaves the computer. */
final class BaseStore {
	/** What the player decided. Deleted places are remembered too: that is how they never come back. */
	enum Status {
		FOUND, SAVED, DELETED;

		Component label(int count) {
			return Component.translatable("menu.umbra.bases." + name().toLowerCase(Locale.ROOT), count);
		}
	}

	static final class Base {
		final ResourceKey<Level> dimension;
		/** Null for a base of players. */
		final BaseFinder.@Nullable Structure structure;
		BlockPos min;
		BlockPos max;
		Map<BaseFinder.Clue, Integer> clues;
		Status status = Status.FOUND;
		String name = "";
		/** Only for saved ones. */
		boolean shown = true;

		Base(ResourceKey<Level> dimension, BaseFinder.@Nullable Structure structure, BlockPos min, BlockPos max, Map<BaseFinder.Clue, Integer> clues) {
			this.dimension = dimension;
			this.structure = structure;
			this.min = min;
			this.max = max;
			this.clues = clues;
		}

		Vec3 center() {
			return new Vec3((min.getX() + max.getX() + 1) / 2.0, (min.getY() + max.getY() + 1) / 2.0, (min.getZ() + max.getZ() + 1) / 2.0);
		}

		String title() {
			return !name.isBlank() ? name : structure == null ? Component.translatable("menu.umbra.bases.unknown").getString() : structure.label().getString();
		}

		boolean isNear(Base other) {
			return dimension == other.dimension && min.getX() - SAME_BASE_DISTANCE <= other.max.getX() && max.getX() + SAME_BASE_DISTANCE >= other.min.getX()
					&& min.getZ() - SAME_BASE_DISTANCE <= other.max.getZ() && max.getZ() + SAME_BASE_DISTANCE >= other.min.getZ();
		}

		/** Seen again, maybe from another side: only a part of it may be loaded, so it never shrinks. */
		private boolean merge(Base seen) {
			BlockPos newMin = BlockPos.min(min, seen.min);
			BlockPos newMax = BlockPos.max(max, seen.max);
			boolean better = BaseFinder.score(seen.clues) > BaseFinder.score(clues);

			if (!better && newMin.equals(min) && newMax.equals(max)) {
				return false;
			}

			min = newMin;
			max = newMax;
			clues = better ? seen.clues : clues;
			return true;
		}
	}

	private static final Logger LOGGER = LoggerFactory.getLogger(UmbraClient.MOD_ID);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("umbra-bases.json");
	private static final int SAME_BASE_DISTANCE = 24;
	private static final int SAVE_TICKS = 100;

	/** Oldest first. */
	private static final List<Base> BASES = new ArrayList<>();
	/** Null when the world cannot be recognised later: its bases are then only kept until the player leaves. */
	private static @Nullable String world;
	private static boolean dirty;
	private static int saveIn;
	private static int version;

	private BaseStore() {
	}

	static List<Base> all() {
		return BASES;
	}

	/** Changes with the list, for the screen that shows it. */
	static int version() {
		return version;
	}

	/** Latest first. */
	static List<Base> with(Status status) {
		return BASES.stream().filter(base -> base.status == status).toList().reversed();
	}

	/** Adds what was just seen, unless it is already known. Returns whether it is new. */
	static boolean add(Base seen) {
		Base known = null;

		// A decision of the player comes before a mere finding.
		for (Status status : new Status[] {Status.SAVED, Status.DELETED, Status.FOUND}) {
			for (Base base : BASES) {
				if (known == null && base.status == status && base.structure == seen.structure && base.isNear(seen)) {
					known = base;
				}
			}
		}

		if (known == null) {
			BASES.add(seen);
			changed();
			return true;
		}

		Base kept = known;
		boolean changed = kept.merge(seen);
		changed |= BASES.removeIf(base -> base != kept && base.status == Status.FOUND && base.structure == seen.structure && base.isNear(seen));

		if (changed) {
			changed();
		}

		return false;
	}

	/** Forgets a base that turned out to be a part of a structure, unless the player saved it. */
	static void retract(Base seen) {
		if (BASES.removeIf(base -> base.status == Status.FOUND && base.structure == null && base.isNear(seen))) {
			changed();
		}
	}

	/** To be saved soon. */
	static void changed() {
		version++;
		dirty = true;
	}

	static void setStatus(Base base, Status status) {
		base.status = status;
		changed();
		save();
	}

	static void tick() {
		if (dirty && --saveIn <= 0) {
			save();
		}
	}

	/** On joining a world. */
	static void open(Minecraft client) {
		save();
		BASES.clear();
		version++;
		world = worldKey(client);

		if (world == null) {
			return;
		}

		JsonObject root = readFile();

		if (root.has(world)) {
			for (JsonElement element : root.getAsJsonArray(world)) {
				try {
					BASES.add(fromJson(element.getAsJsonObject()));
				} catch (RuntimeException e) {
					LOGGER.warn("Ignored an unreadable base: {}", e.toString());
				}
			}
		}
	}

	private static @Nullable String worldKey(Minecraft client) {
		var local = client.getSingleplayerServer();

		if (local != null) {
			return "world:" + local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
		}

		ServerData server = client.getCurrentServer();
		// The address of a world open to the local network changes each time.
		return server == null ? null : server.isLan() ? "lan:" + server.name : "server:" + server.ip.toLowerCase(Locale.ROOT);
	}

	private static JsonObject readFile() {
		if (Files.exists(FILE)) {
			try {
				JsonObject root = GSON.fromJson(Files.readString(FILE), JsonObject.class);
				return root == null ? new JsonObject() : root;
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Could not read {}, it is put aside: {}", FILE, e.toString());

				try {
					Files.move(FILE, FILE.resolveSibling("umbra-bases.json.bad"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException moveError) {
					LOGGER.warn("Could not move it: {}", moveError.toString());
				}
			}
		}

		return new JsonObject();
	}

	static void save() {
		saveIn = SAVE_TICKS;

		if (!dirty || world == null) {
			return;
		}

		dirty = false;
		JsonArray bases = new JsonArray();
		BASES.forEach(base -> bases.add(toJson(base)));
		JsonObject root = readFile();
		root.add(world, bases);

		try {
			Files.createDirectories(FILE.getParent());
			Path temporary = FILE.resolveSibling("umbra-bases.json.tmp");
			Files.writeString(temporary, GSON.toJson(root));
			Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.warn("Could not save {}: {}", FILE, e.toString());
		}
	}

	private static JsonObject toJson(Base base) {
		JsonObject json = new JsonObject();
		json.addProperty("dimension", base.dimension.identifier().toString());
		json.addProperty("status", base.status.name());
		json.addProperty("name", base.name);
		json.addProperty("shown", base.shown);

		if (base.structure != null) {
			json.addProperty("structure", base.structure.name());
		}

		json.add("min", position(base.min));
		json.add("max", position(base.max));
		JsonObject clues = new JsonObject();
		base.clues.forEach((clue, count) -> clues.addProperty(clue.name(), count));
		json.add("clues", clues);
		return json;
	}

	private static Base fromJson(JsonObject json) {
		Map<BaseFinder.Clue, Integer> clues = new EnumMap<>(BaseFinder.Clue.class);
		json.getAsJsonObject("clues").entrySet().forEach(entry -> clues.put(BaseFinder.Clue.valueOf(entry.getKey()), entry.getValue().getAsInt()));
		Base base = new Base(ResourceKey.create(Registries.DIMENSION, Identifier.parse(json.get("dimension").getAsString())),
				json.has("structure") ? BaseFinder.Structure.valueOf(json.get("structure").getAsString()) : null,
				position(json.getAsJsonArray("min")), position(json.getAsJsonArray("max")), clues);
		base.status = Status.valueOf(json.get("status").getAsString());
		base.name = json.get("name").getAsString();
		base.shown = json.get("shown").getAsBoolean();
		return base;
	}

	private static JsonArray position(BlockPos pos) {
		JsonArray array = new JsonArray();
		array.add(pos.getX());
		array.add(pos.getY());
		array.add(pos.getZ());
		return array;
	}

	private static BlockPos position(JsonArray array) {
		return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
	}
}
