package umbra.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** Line along the way the player came, since the option was switched on or the dimension changed. */
final class Trail {
	private static final double STEP = 1.5;
	/** Farther than this in one step is a teleportation. */
	private static final double MAX_STEP = 20;
	private static final int MAX_POINTS = 4000;

	/** Null marks a gap. */
	private static final List<@Nullable Vec3> POINTS = new ArrayList<>();
	private static @Nullable Vec3 last;
	private static @Nullable ClientLevel level;

	private Trail() {
	}

	static void tick(Minecraft client) {
		if (client.level == null || client.player == null || !Feature.TRAIL.enabled() || level != client.level) {
			POINTS.clear();
			last = null;
			level = client.level;
			return;
		}

		Vec3 position = client.player.position().add(0, 0.2, 0);
		double distance = last == null ? STEP : last.distanceTo(position);

		if (distance >= STEP) {
			if (distance > MAX_STEP) {
				POINTS.add(null);
			}

			POINTS.add(position);
			last = position;

			if (POINTS.size() > MAX_POINTS) {
				POINTS.subList(0, MAX_POINTS / 10).clear();
			}
		}
	}

	static void build(Vec3 camera, RegionMesh.Vertices lines) {
		int color = Palette.TRAIL.rgb();

		for (int i = 1; i < POINTS.size(); i++) {
			Vec3 from = POINTS.get(i - 1);
			Vec3 to = POINTS.get(i);

			if (from != null && to != null) {
				lines.add(0, (float) (from.x - camera.x), (float) (from.y - camera.y), (float) (from.z - camera.z), 0, 0, 0, color, 0xFF);
				lines.add(0, (float) (to.x - camera.x), (float) (to.y - camera.y), (float) (to.z - camera.z), 0, 0, 0, color, 0xFF);
			}
		}
	}
}
