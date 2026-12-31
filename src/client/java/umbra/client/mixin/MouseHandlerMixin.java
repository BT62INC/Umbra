package umbra.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;

import umbra.client.Freecam;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void umbra$turnCameraInstead(LocalPlayer player, double yaw, double pitch, Operation<Void> original) {
		if (Freecam.active()) {
			Freecam.turn(yaw, pitch);
		} else {
			original.call(player, yaw, pitch);
		}
	}
}
