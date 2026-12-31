package umbra.client;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.warden.AngerLevel;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Bubble around each warden showing how far it hears, alert when one appears, and the nearest one at the top of the screen. */
final class WardenAlert {
	/** Warden.VibrationUser.getListenerRadius(). */
	private static final int HEARING_RADIUS = 16;
	private static final int CIRCLE_POINTS = 64;
	private static final int BAR_WIDTH = 80;
	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

	private static final IntSet KNOWN = new IntOpenHashSet();
	private static @Nullable ClientLevel level;
	private static @Nullable Warden nearest;

	private WardenAlert() {
	}

	static void tick(Minecraft client) {
		nearest = null;

		if (client.level == null || client.player == null || !Feature.WARDEN_BUBBLE.enabled()) {
			KNOWN.clear();
			return;
		}

		if (level != client.level) {
			level = client.level;
			KNOWN.clear();
		}

		IntSet present = new IntOpenHashSet();

		for (Entity entity : level.entitiesForRendering()) {
			if (entity instanceof Warden warden && warden.isAlive()) {
				present.add(warden.getId());

				if (nearest == null || warden.distanceToSqr(client.player) < nearest.distanceToSqr(client.player)) {
					nearest = warden;
				}

				if (!KNOWN.contains(warden.getId())) {
					client.getToastManager().addToast(new UmbraToast(WardenAlert.class, Component.translatable("toast.umbra.warden"), 0xFFFF5555,
							Component.translatable("toast.umbra.warden.distance", Math.round(warden.distanceTo(client.player))), new ItemStack(Items.SCULK_SHRIEKER), 5000));
					client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.6F));
				}
			}
		}

		KNOWN.clear();
		KNOWN.addAll(present);
	}

	private static int color(Warden warden) {
		int anger = warden.getClientAngerLevel();
		return anger >= AngerLevel.ANGRY.getMinimumAnger() ? 0xFF3030 : anger >= AngerLevel.AGITATED.getMinimumAnger() ? 0xFFA030 : 0x30D0E0;
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (client.level == null || !Feature.WARDEN_BUBBLE.enabled()) {
			return;
		}

		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		for (Entity entity : client.level.entitiesForRendering()) {
			if (entity instanceof Warden warden && warden.isAlive()) {
				int color = color(warden);
				EntityHighlights.addBox(entity, partialTick, camera, quads, lines, color);
				Vec3 center = entity.getPosition(partialTick).add(0, entity.getBbHeight() / 2, 0).subtract(camera);

				for (int axis = 0; axis < 3; axis++) {
					for (int i = 0; i < CIRCLE_POINTS; i++) {
						addCirclePoint(lines, axis, i, center, color);
						addCirclePoint(lines, axis, i + 1, center, color);
					}
				}
			}
		}
	}

	private static void addCirclePoint(RegionMesh.Vertices lines, int axis, int index, Vec3 center, int color) {
		double angle = 2 * Math.PI * index / CIRCLE_POINTS;
		lines.add(axis, 0, (float) Math.cos(angle) * HEARING_RADIUS, (float) Math.sin(angle) * HEARING_RADIUS,
				(float) center.x, (float) center.y, (float) center.z, color, 0xC0);
	}

	static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();
		Warden warden = nearest;

		if (warden == null || client.player == null) {
			return;
		}

		Vec3 toWarden = warden.position().subtract(client.player.position());
		double yaw = Math.toDegrees(Math.atan2(-toWarden.x, toWarden.z)) - client.gameRenderer.getMainCamera().yRot();
		String arrow = ARROWS[Math.floorMod(Math.round(yaw / 45), 8)];
		int anger = warden.getClientAngerLevel();
		String state = warden.hasPose(Pose.EMERGING) ? "emerging" : warden.hasPose(Pose.DIGGING) ? "digging"
				: anger >= AngerLevel.ANGRY.getMinimumAnger() ? "angry" : anger >= AngerLevel.AGITATED.getMinimumAnger() ? "agitated" : "calm";
		Component text = Component.literal("Warden " + Math.round(warden.distanceTo(client.player)) + " m " + arrow + "  ")
				.append(Component.translatable("warden.umbra." + state));
		int center = graphics.guiWidth() / 2;
		int width = Math.max(BAR_WIDTH, client.font.width(text)) + 10;
		int top = 22;
		int color = 0xFF000000 | color(warden);
		graphics.fill(center - width / 2, top, center + width / 2, top + 21, 0xC0101018);
		graphics.drawCenteredString(client.font, text, center, top + 4, color);
		float ratio = Mth.clamp((float) anger / AngerLevel.ANGRY.getMinimumAnger(), 0, 1);
		graphics.fill(center - BAR_WIDTH / 2, top + 15, center + BAR_WIDTH / 2, top + 18, 0xFF303038);
		graphics.fill(center - BAR_WIDTH / 2, top + 15, center - BAR_WIDTH / 2 + Math.round(BAR_WIDTH * ratio), top + 18, color);
	}
}
