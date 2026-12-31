package umbra.client;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Players and minecarts move, so their boxes are rebuilt every frame, relative to the camera. */
final class EntityHighlights {
	private static final int PLAYER_COLOR = 0xFF4040;
	private static final int MINECART_COLOR = 0xFFFFFF;

	private EntityHighlights() {
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (client.level == null) {
			return;
		}

		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		if (Feature.MINECARTS.enabled()) {
			for (Entity entity : client.level.entitiesForRendering()) {
				if (entity instanceof AbstractMinecart) {
					addBox(entity, partialTick, camera, quads, lines, MINECART_COLOR);
				}
			}
		}

		if (Feature.PLAYERS.enabled()) {
			var forward = client.gameRenderer.getMainCamera().forwardVector();

			for (AbstractClientPlayer player : client.level.players()) {
				if (isTracked(client, player)) {
					AABB box = addBox(player, partialTick, camera, quads, lines, PLAYER_COLOR);
					Vec3 center = box.getCenter();
					lines.add(0, forward.x(), forward.y(), forward.z(), 0, 0, 0, PLAYER_COLOR, 0xC0);
					lines.add(0, (float) center.x, (float) center.y, (float) center.z, 0, 0, 0, PLAYER_COLOR, 0xC0);
				}
			}
		}
	}

	private static boolean isTracked(Minecraft client, AbstractClientPlayer player) {
		return player != client.player && !player.isSpectator();
	}

	private static AABB addBox(Entity entity, float partialTick, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines, int color) {
		Vec3 offset = entity.getPosition(partialTick).subtract(entity.position()).subtract(camera);
		AABB box = entity.getBoundingBox().move(offset);
		RegionMesh.addBox(quads, lines, (float) box.minX, (float) box.minY, (float) box.minZ,
				(float) box.getXsize(), (float) box.getYsize(), (float) box.getZsize(), color, 0x50);
		return box;
	}

	/** Name and distance above each player. */
	static void renderLabels(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();

		if (!Feature.PLAYERS.enabled() || !Feature.NAMES.enabled() || client.level == null || client.player == null) {
			return;
		}

		float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
		Camera camera = client.gameRenderer.getMainCamera();

		for (AbstractClientPlayer player : client.level.players()) {
			if (!isTracked(client, player)) {
				continue;
			}

			Vec3 head = player.getPosition(partialTick).add(0, player.getBbHeight() + 0.5, 0);
			Vec3 toHead = head.subtract(camera.position());

			if (toHead.dot(new Vec3(camera.forwardVector())) <= 0.05) {
				continue;
			}

			Vec3 screen = client.gameRenderer.projectPointToScreen(head);
			int x = (int) ((screen.x + 1) / 2 * graphics.guiWidth());
			int y = (int) ((1 - screen.y) / 2 * graphics.guiHeight());
			Component text = Component.literal(player.getName().getString() + " " + Math.round(client.player.distanceTo(player)) + " m");
			graphics.drawCenteredString(client.font, text, x, y - 9, 0xFFFF7070);
		}
	}
}
