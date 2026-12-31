package umbra.client;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.chat.Component;

/** Every highlight colour the player can change. */
enum Palette {
	CAVES(0x8CF078, true),
	SCULK(0x00DCFF, true),
	SHRIEKERS(0xFF7A00, true),
	CATALYSTS(0xFF3DDC, true),
	CHESTS(0xFFC814, true),
	ENDER_CHESTS(0x9B5CFF, true),
	BARRELS(0xC98A4A, true),
	SPAWNERS(0xFF2060, true),
	NETHER_PORTALS(0xA020FF, true),
	END_PORTALS(0x20E0C0, true),
	CROPS(0x40FF60, true),
	BLOCK_SEARCH(0xFF60FF, true),
	MINECARTS(0xFFFFFF, false),
	GROUND_ITEMS(0x2EE6A8, false),
	PLAYERS(0xFF4040, false),
	HOSTILE_MOBS(0xFF9A1F, false),
	FRIENDLY_MOBS(0xB6FF3D, false),
	SPAWN_ALWAYS(0xFF3030, false),
	SPAWN_NIGHT(0xFFE040, false),
	TARGETING(0xFF00C8, false),
	BEACONS(0x60E8FF, false),
	EXPLOSIONS(0xFF5020, false),
	SEARCH(0xFF50A0, false),
	BASES(0xFFD000, false),
	SAVED_BASES(0x50FF70, false),
	TRAIL(0x40C0FF, false);

	private final int defaultRgb;
	/** Part of the meshes built from chunks, which must then be made again. */
	private final boolean inMeshes;
	/** Read by the worker thread. */
	private volatile int rgb;

	Palette(int defaultRgb, boolean inMeshes) {
		this.defaultRgb = defaultRgb;
		this.inMeshes = inMeshes;
		this.rgb = defaultRgb;
	}

	String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	Component label() {
		return Component.translatable("color.umbra." + id());
	}

	int rgb() {
		return rgb;
	}

	int defaultRgb() {
		return defaultRgb;
	}

	boolean isDefault() {
		return rgb == defaultRgb;
	}

	String hex() {
		return String.format(Locale.ROOT, "#%06X", rgb);
	}

	/** Null when the text is not a colour such as #FF8800. */
	static @Nullable Integer parse(String text) {
		return text.matches("#?[0-9a-fA-F]{6}") ? Integer.parseInt(text.substring(text.length() - 6), 16) : null;
	}

	void load(int newRgb) {
		rgb = newRgb;
	}

	void set(int newRgb) {
		if (rgb != newRgb) {
			rgb = newRgb;
			Settings.save();

			if (inMeshes) {
				HighlightTracker.INSTANCE.onLayersChanged();
			}
		}
	}
}
