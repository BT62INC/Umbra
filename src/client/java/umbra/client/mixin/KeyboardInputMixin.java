package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

import umbra.client.AutoFarm;
import umbra.client.AutoTrade;
import umbra.client.Freecam;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void umbra$moveCameraInstead(CallbackInfo ci) {
		if (Freecam.active()) {
			Freecam.move(keyPresses);
			keyPresses = Input.EMPTY;
			moveVector = Vec2.ZERO;
			return;
		}

		Input walk = AutoFarm.walkInput();

		if (walk == null) {
			walk = AutoTrade.walkInput();
		}

		if (walk != null) {
			keyPresses = walk;
			moveVector = AutoFarm.moveVector(walk);
		}
	}
}
