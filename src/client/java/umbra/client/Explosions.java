package umbra.client;

import java.util.Locale;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.phys.Vec3;

/** Countdown and reach of lit TNT and of creepers about to blow up, with a warning when the player is too close. */
final class Explosions {
	private static final double RANGE = 64;
	/** Entities are hurt up to twice the power of the explosion: 4 for TNT, 3 for a creeper, 6 when charged. */
	private static final int TNT_REACH = 8;
	private static final int CREEPER_REACH = 6;
	private static final int CHARGED_CREEPER_REACH = 12;
	private static final int CREEPER_FUSE = 30;

	private Explosions() {
	}

	/** Ticks left, or -1 when nothing is going to explode. */
	private static float fuse(Entity entity) {
		return switch (entity) {
			case PrimedTnt tnt -> tnt.getFuse();
			case MinecartTNT minecart -> minecart.getFuse();
			// getSwelling() is a share of the fuse minus two ticks.
			case Creeper creeper when creeper.isAlive() && creeper.getSwelling(1) > 0 -> Math.max(0, CREEPER_FUSE - creeper.getSwelling(1) * (CREEPER_FUSE - 2));
			default -> -1;
		};
	}

	private static int reach(Entity entity) {
		return entity instanceof Creeper creeper ? creeper.isPowered() ? CHARGED_CREEPER_REACH : CREEPER_REACH : TNT_REACH;
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (client.level == null || !Feature.EXPLOSIONS.enabled()) {
			return;
		}

		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int color = Palette.EXPLOSIONS.rgb();

		for (Entity entity : client.level.entitiesForRendering()) {
			if (fuse(entity) >= 0 && entity.position().closerThan(camera, RANGE)) {
				Vec3 center = EntityHighlights.addBox(entity, partialTick, camera, quads, lines, color).getCenter();
				EntityHighlights.addSphere(lines, center, reach(entity), color);
			}
		}
	}

	static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();

		if (client.level == null || client.player == null || !Feature.EXPLOSIONS.enabled()) {
			return;
		}

		float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
		Entity danger = null;
		float dangerFuse = Float.MAX_VALUE;

		for (Entity entity : client.level.entitiesForRendering()) {
			float fuse = fuse(entity);

			if (fuse < 0 || !entity.closerThan(client.player, RANGE)) {
				continue;
			}

			EntityHighlights.drawAt(client, graphics, entity.getPosition(partialTick).add(0, entity.getBbHeight() + 0.5, 0), seconds(fuse),
					Palette.EXPLOSIONS.rgb(), -19);

			if (fuse < dangerFuse && entity.closerThan(client.player, reach(entity))) {
				danger = entity;
				dangerFuse = fuse;
			}
		}

		if (danger != null) {
			Component text = Component.translatable("info.umbra.explosion", danger.getName(), seconds(dangerFuse));
			graphics.drawCenteredString(client.font, text, graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 24, 0xFFFF4040);
		}
	}

	private static String seconds(float ticks) {
		return String.format(Locale.ROOT, "%.1f s", ticks / 20);
	}
}
