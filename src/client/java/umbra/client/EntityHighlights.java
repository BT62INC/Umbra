package umbra.client;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Players, mobs, items and minecarts move, so their boxes are rebuilt every frame, relative to the camera. */
final class EntityHighlights {
	private static final int PLAYER_COLOR = 0xFF4040;
	private static final int HOSTILE_COLOR = 0xFF9A1F;
	private static final int FRIENDLY_COLOR = 0xB6FF3D;
	private static final int MINECART_COLOR = 0xFFFFFF;
	private static final int ITEM_COLOR = 0x2EE6A8;
	private static final double HEALTH_RANGE = 24;
	private static final double ITEM_LABEL_RANGE = 32;
	private static final int SIGHT_CHECK_TICKS = 4;

	private static final IntSet IN_SIGHT = new IntOpenHashSet();

	private EntityHighlights() {
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (client.level == null) {
			return;
		}

		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		if (!Feature.MINECARTS.enabled() && !Feature.GROUND_ITEMS.enabled() && !isTracking()) {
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
			} else if (Feature.GROUND_ITEMS.enabled() && entity instanceof ItemEntity) {
				addBox(entity, partialTick, camera, quads, lines, ITEM_COLOR);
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

	static AABB addBox(Entity entity, float partialTick, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines, int color) {
		Vec3 offset = entity.getPosition(partialTick).subtract(entity.position()).subtract(camera);
		AABB box = entity.getBoundingBox().move(offset);
		RegionMesh.addBox(quads, lines, (float) box.minX, (float) box.minY, (float) box.minZ,
				(float) box.getXsize(), (float) box.getYsize(), (float) box.getZsize(), color, 0x50);
		return box;
	}

	/** Finds the living entities whose health is shown: close ones in plain sight. Checked now and then because it casts rays. */
	static void tick(Minecraft client) {
		if (client.level == null || client.player == null || !Feature.ENTITY_HEALTH.enabled()) {
			IN_SIGHT.clear();
			return;
		}

		if (client.player.tickCount % SIGHT_CHECK_TICKS != 0) {
			return;
		}

		IN_SIGHT.clear();
		Vec3 eye = client.gameRenderer.getMainCamera().position();

		for (Entity entity : client.level.entitiesForRendering()) {
			if (hasHealthLabel(client, entity) && entity.position().closerThan(eye, HEALTH_RANGE)
					&& client.level.clip(new ClipContext(eye, entity.getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, client.player))
							.getType() == HitResult.Type.MISS) {
				IN_SIGHT.add(entity.getId());
			}
		}
	}

	private static boolean hasHealthLabel(Minecraft client, Entity entity) {
		return entity instanceof LivingEntity && !(entity instanceof ArmorStand) && entity.isAlive()
				&& entity != client.player && !entity.isSpectator() && !entity.isInvisible();
	}

	/** Names of tracked entities and ground items, and health. */
	static void renderLabels(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();

		if (client.level != null && client.player != null) {
			ItemSearch.renderLabels(client, graphics);
		}

		boolean names = isTracking() && Feature.NAMES.enabled();

		if (!names && !Feature.GROUND_ITEMS.enabled() && !Feature.ENTITY_HEALTH.enabled() || client.level == null || client.player == null) {
			return;
		}

		float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
		Vec3 eye = client.gameRenderer.getMainCamera().position();

		for (Entity entity : client.level.entitiesForRendering()) {
			int color = trackerColor(client, entity);

			if (names && color != 0) {
				String name = entity.getName().getString() + " " + Math.round(client.player.distanceTo(entity)) + " m";
				drawAbove(client, graphics, entity, partialTick, name, color, -9);
			}

			if (Feature.ENTITY_HEALTH.enabled() && entity instanceof LivingEntity living
					&& (IN_SIGHT.contains(entity.getId()) || color != 0 && hasHealthLabel(client, entity))) {
				float ratio = Mth.clamp(living.getHealth() / living.getMaxHealth(), 0, 1);
				drawAbove(client, graphics, entity, partialTick, healthText(living), Mth.hsvToRgb(ratio / 3, 0.8F, 1), 1);
			}

			if (Feature.GROUND_ITEMS.enabled() && entity instanceof ItemEntity item && item.position().closerThan(eye, ITEM_LABEL_RANGE)) {
				ItemStack stack = item.getItem();
				String count = stack.getCount() > 1 ? " x" + stack.getCount() : "";
				drawAbove(client, graphics, entity, partialTick, stack.getHoverName().getString() + count, ITEM_COLOR, -9);
			}
		}
	}

	private static String healthText(LivingEntity entity) {
		String text = "❤ " + round(entity.getHealth()) + "/" + round(entity.getMaxHealth());
		return entity.getAbsorptionAmount() > 0 ? text + " +" + round(entity.getAbsorptionAmount()) : text;
	}

	/** One decimal, only when there is one. Rounded up, so that a living entity never shows 0. */
	private static String round(float health) {
		int tenths = Mth.ceil(health * 10);
		return tenths % 10 == 0 ? String.valueOf(tenths / 10) : tenths / 10 + "." + tenths % 10;
	}

	private static void drawAbove(Minecraft client, GuiGraphics graphics, Entity entity, float partialTick, String text, int color, int offsetY) {
		drawAt(client, graphics, entity.getPosition(partialTick).add(0, entity.getBbHeight() + 0.5, 0), text, color, offsetY);
	}

	/** Text at a place in the world. */
	static void drawAt(Minecraft client, GuiGraphics graphics, Vec3 head, String text, int color, int offsetY) {
		Camera camera = client.gameRenderer.getMainCamera();

		if (head.subtract(camera.position()).dot(new Vec3(camera.forwardVector())) <= 0.05) {
			return;
		}

		Vec3 screen = client.gameRenderer.projectPointToScreen(head);
		int x = (int) ((screen.x + 1) / 2 * graphics.guiWidth());
		int y = (int) ((1 - screen.y) / 2 * graphics.guiHeight());
		graphics.drawCenteredString(client.font, text, x, y + offsetY, 0xFF000000 | color);
	}
}
