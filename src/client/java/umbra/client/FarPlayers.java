package umbra.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.waypoints.TrackedWaypoint;
import net.minecraft.world.waypoints.Waypoint;
import net.minecraft.world.waypoints.WaypointTransmitter;

/**
 * Players too far away to be sent as entities, from what the server sends for the locator bar of the game: their block when their chunk is loaded,
 * then only their chunk, and only a direction when they are really far. Nothing for those who sneak, or when the server has no locator bar.
 */
final class FarPlayers {
	/** The ones of TrackedWaypoint.Type, which is not public. */
	private static final int BLOCK = 1;
	private static final int CHUNK = 2;
	private static final int DIRECTION = 3;
	/** Drawn at most this far, and smaller: looks the same, and the game does not cut it. */
	private static final double DRAWN_DISTANCE = 48;

	/** @param pos its feet, or null with only a direction */
	private record Far(String name, int type, @Nullable Vec3 pos, Vec3 direction) {
	}

	private static List<Far> found = List.of();

	private FarPlayers() {
	}

	static void tick(Minecraft client) {
		if (client.level == null || client.player == null || !Feature.FAR_PLAYERS.enabled()) {
			found = List.of();
			return;
		}

		List<Far> players = new ArrayList<>();
		client.player.connection.getWaypointManager().forEachWaypoint(client.player, waypoint -> {
			Far far = read(client, waypoint);

			if (far != null) {
				players.add(far);
			}
		});
		found = players;
	}

	/** Its fields are not public, but it can write itself as in a packet. */
	private static @Nullable Far read(Minecraft client, TrackedWaypoint waypoint) {
		UUID id = waypoint.id().left().orElse(null);
		PlayerInfo info = id == null ? null : client.player.connection.getPlayerInfo(id);

		// The tracker already shows those who are loaded.
		if (info == null || id.equals(client.player.getUUID()) || client.level.getPlayerByUUID(id) != null || !Filters.showsPlayer(info.getProfile().name())) {
			return null;
		}

		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

		try {
			waypoint.write(buffer);
			buffer.readEither(UUIDUtil.STREAM_CODEC, FriendlyByteBuf::readUtf);
			Waypoint.Icon.STREAM_CODEC.decode(buffer);
			int type = buffer.readVarInt();
			String name = info.getProfile().name();

			return switch (type) {
				case BLOCK -> new Far(name, type, new Vec3(buffer.readVarInt() + 0.5, buffer.readVarInt(), buffer.readVarInt() + 0.5), Vec3.ZERO);
				// Its height is not sent.
				case CHUNK -> new Far(name, type, new Vec3(buffer.readVarInt() * 16 + 8, client.player.getY(), buffer.readVarInt() * 16 + 8), Vec3.ZERO);
				case DIRECTION -> {
					double yaw = buffer.readFloat();
					yield new Far(name, type, null, new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)));
				}
				default -> null;
			};
		} finally {
			buffer.release();
		}
	}

	/** From the camera to where it is drawn. */
	private static Vec3 offset(Far far, Vec3 camera, double height) {
		if (far.pos() == null) {
			return far.direction().scale(DRAWN_DISTANCE);
		}

		Vec3 to = far.pos().add(0, height, 0).subtract(camera);
		return to.scale(scale(to));
	}

	private static double scale(Vec3 to) {
		return Math.min(1, DRAWN_DISTANCE / Math.max(1, to.length()));
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (found.isEmpty()) {
			return;
		}

		var forward = client.gameRenderer.getMainCamera().forwardVector();
		int color = 0xFF000000 | Palette.PLAYERS.rgb();

		for (Far far : found) {
			Vec3 center = offset(far, camera, 0.9);
			lines.add(0, forward.x(), forward.y(), forward.z(), 0, 0, 0, color, 0xC0);
			lines.add(0, (float) center.x, (float) center.y, (float) center.z, 0, 0, 0, color, 0xC0);

			if (far.type() == BLOCK) {
				double scale = scale(far.pos().add(0, 0.9, 0).subtract(camera));
				float width = (float) (0.6 * scale);
				float height = (float) (1.8 * scale);
				RegionMesh.addBox(quads, lines, (float) center.x - width / 2, (float) center.y - height / 2, (float) center.z - width / 2,
						width, height, width, color, 0x50);
			}
		}
	}

	static void renderLabels(Minecraft client, GuiGraphics graphics) {
		if (!Feature.NAMES.enabled()) {
			return;
		}

		Vec3 camera = client.gameRenderer.getMainCamera().position();

		for (Far far : found) {
			String distance = switch (far.type()) {
				case BLOCK -> Math.round(client.player.position().distanceTo(far.pos())) + " m";
				case CHUNK -> "~" + Math.round(client.player.position().distanceTo(far.pos())) + " m";
				default -> "> " + WaypointTransmitter.REALLY_FAR_DISTANCE + " m";
			};
			EntityHighlights.drawAt(client, graphics, camera.add(offset(far, camera, 2.3)), far.name() + " " + distance, Palette.PLAYERS.rgb(), -9);
		}
	}
}
