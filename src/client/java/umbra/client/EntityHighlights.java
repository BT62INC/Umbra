package umbra.client;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Players, mobs and minecarts move, so their boxes are rebuilt every frame, relative to the camera. */
final class EntityHighlights {
	private static final int PLAYER_COLOR = 0xFF4040;
	private static final int HOSTILE_COLOR = 0xFF9A1F;
	private static final int FRIENDLY_COLOR = 0xB6FF3D;
	private static final int MINECART_COLOR = 0xFFFFFF;

	private EntityHighlights() {
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (client.level == null) {
			return;
		}

		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		if (!Feature.MINECARTS.enabled() && !isTracking()) {
			return;
		}

		var forward = client.gameRenderer.getMainCamera().forwardVector();

		for (Entity entity : client.level.entitiesForRendering()) {
			int color = trackerColor(client, entity);

			if (color != 0) {
				Vec3 center = addBox(entity, partialTick, camera, quads, lines, color).getCenter();
				lines.add(0, forward.x(), forward.y(), forward.z(), 0, 0, 0, color, 0xC0);
				lines.add(0, (float) center.x, (float) center.y, (float) center.z, 0, 0, 0, color, 0xC0);
			} else if (Feature.MINECARTS.enabled() && entity instanceof AbstractMinecart) {
				addBox(entity, partialTick, camera, quads, lines, MINECART_COLOR);
			}
		}
	}

	private static boolean isTracking() {
		return Feature.PLAYERS.enabled() || Feature.HOSTILE_MOBS.enabled() || Feature.FRIENDLY_MOBS.enabled();
	}

	/** Returns 0 for entities that are not tracked. Neutral mobs (wolves, bees...) count as friendly, except monsters such as endermen. */
	private static int trackerColor(Minecraft client, Entity entity) {
		if (entity instanceof Player player) {
			return Feature.PLAYERS.enabled() && player != client.player && !player.isSpectator() ? PLAYER_COLOR : 0;
		} else if (entity instanceof Enemy) {
			return Feature.HOSTILE_MOBS.enabled() && entity.isAlive() ? HOSTILE_COLOR : 0;
		} else if (entity instanceof Mob) {
			return Feature.FRIENDLY_MOBS.enabled() && entity.isAlive() ? FRIENDLY_COLOR : 0;
		}

		return 0;
	}

	private static AABB addBox(Entity entity, float partialTick, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines, int color) {
		Vec3 offset = entity.getPosition(partialTick).subtract(entity.position()).subtract(camera);
		AABB box = entity.getBoundingBox().move(offset);
		RegionMesh.addBox(quads, lines, (float) box.minX, (float) box.minY, (float) box.minZ,
				(float) box.getXsize(), (float) box.getYsize(), (float) box.getZsize(), color, 0x50);
		return box;
	}

	/** Name and distance above each tracked entity. */
	static void renderLabels(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();

		if (!isTracking() || !Feature.NAMES.enabled() || client.level == null || client.player == null) {
			return;
		}

		float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
		Camera camera = client.gameRenderer.getMainCamera();

		for (Entity entity : client.level.entitiesForRendering()) {
			int color = trackerColor(client, entity);

			if (color == 0) {
				continue;
			}

			Vec3 head = entity.getPosition(partialTick).add(0, entity.getBbHeight() + 0.5, 0);
			Vec3 toHead = head.subtract(camera.position());

			if (toHead.dot(new Vec3(camera.forwardVector())) <= 0.05) {
				continue;
			}

			Vec3 screen = client.gameRenderer.projectPointToScreen(head);
			int x = (int) ((screen.x + 1) / 2 * graphics.guiWidth());
			int y = (int) ((1 - screen.y) / 2 * graphics.guiHeight());
			Component text = Component.literal(entity.getName().getString() + " " + Math.round(client.player.distanceTo(entity)) + " m");
			graphics.drawCenteredString(client.font, text, x, y - 9, 0xFF000000 | color);
		}
	}
}
