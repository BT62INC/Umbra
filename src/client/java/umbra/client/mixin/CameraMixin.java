package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import umbra.client.Freecam;

@Mixin(Camera.class)
public abstract class CameraMixin {
	/** True makes the game draw the player's own body. */
	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "setup", at = @At("TAIL"))
	private void umbra$freecam(Level level, Entity entity, boolean thirdPerson, boolean mirrored, float partialTick, CallbackInfo ci) {
		if (Freecam.active()) {
			detached = true;
			setRotation(Freecam.yaw(), Freecam.pitch());
			setPosition(Freecam.position(partialTick));
		}
	}
}
