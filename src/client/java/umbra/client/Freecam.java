package umbra.client;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/** Moves only the camera. The player stays still and nothing about the camera is sent to the server. */
public final class Freecam {
	private static final double SPEED = 0.6;
	private static final double SPRINT_FACTOR = 3.0;

	private static @Nullable LocalPlayer owner;
	private static Vec3 position = Vec3.ZERO;
	private static Vec3 previousPosition = Vec3.ZERO;
	private static float yaw;
	private static float pitch;

	private Freecam() {
	}

	public static boolean active() {
		return owner != null;
	}

	static void setActive(boolean on) {
		Minecraft client = Minecraft.getInstance();
		owner = on ? client.player : null;

		if (owner != null) {
			position = previousPosition = owner.getEyePosition();
			yaw = owner.getYRot();
			pitch = owner.getXRot();
		}
	}

	/** Switches off by itself when the player dies, respawns or changes world. */
	static void tick(Minecraft client) {
		if (owner != null && (client.player != owner || !owner.isAlive())) {
			if (client.player != null) {
				Feature.FREECAM.set(false);
			} else {
				Feature.FREECAM.change(false);
			}
		}
	}

	/** Receives the movement keys instead of the player, once per tick. */
	public static void move(Input input) {
		previousPosition = position;
		double forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		double left = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		double up = (input.jump() ? 1 : 0) - (input.shift() ? 1 : 0);
		double angle = Math.toRadians(yaw);
		Vec3 direction = new Vec3(left * Math.cos(angle) - forward * Math.sin(angle), up, forward * Math.cos(angle) + left * Math.sin(angle));

		if (direction.lengthSqr() > 0) {
			position = position.add(direction.normalize().scale(input.sprint() ? SPEED * SPRINT_FACTOR : SPEED));
		}
	}

	/** Same scale as Entity.turn. */
	public static void turn(double deltaYaw, double deltaPitch) {
		yaw += (float) deltaYaw * 0.15F;
		pitch = Mth.clamp(pitch + (float) deltaPitch * 0.15F, -90.0F, 90.0F);
	}

	public static Vec3 position(float partialTick) {
		return previousPosition.lerp(position, partialTick);
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}
}
