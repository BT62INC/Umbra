package umbra.client;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** What is set with a slider: how far each option reaches, and a budget. */
enum Distance {
	/** In chunks. Every step costs a lot more scanning. */
	CAVES(2, 10, 1, 6),
	SPAWN_ZONES(8, 32, 4, 16),
	/** At its maximum there is no limit but the one of the server. */
	TRACKER(16, 128, 8, 128),
	PLAYER_ALERT(16, 128, 8, 64),
	CREEPER_ALERT(6, 32, 2, 12),
	ITEM_NAMES(8, 64, 4, 32),
	LOOK(4, 48, 4, 24),
	HEALTH(8, 64, 4, 24),
	/** Money of the server, for each time {@link AutoAlchemy} is started. */
	ALCHEMY_BUDGET(500, 50_000, 500, 5000);

	final int min;
	final int max;
	private final int step;
	private final int defaultValue;
	private int value;

	Distance(int min, int max, int step, int defaultValue) {
		this.min = min;
		this.max = max;
		this.step = step;
		this.defaultValue = defaultValue;
		this.value = defaultValue;
	}

	String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	Component label() {
		return Component.translatable("distance.umbra." + id());
	}

	Component valueLabel() {
		return isUnlimited() ? Component.translatable("distance.umbra.unlimited")
				: Component.literal(value + (this == CAVES ? " chunks" : this == ALCHEMY_BUDGET ? " $" : " m"));
	}

	boolean isUnlimited() {
		return (this == TRACKER || this == PLAYER_ALERT) && value == max;
	}

	int value() {
		return value;
	}

	/** Rounded to the nearest step. */
	void set(double wanted) {
		value = Mth.clamp(min + (int) Math.round((wanted - min) / step) * step, min, max);
	}

	void reset() {
		value = defaultValue;
	}
}
