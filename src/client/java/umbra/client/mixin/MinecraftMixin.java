package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;

import umbra.client.AutoTrade;
import umbra.client.Freecam;

/** In freecam, clicks would act on whatever the motionless player is facing: ignore them. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void umbra$noAttack(CallbackInfoReturnable<Boolean> cir) {
		if (Freecam.active()) {
			cir.setReturnValue(false);
		}
	}

	@ModifyVariable(method = "continueAttack", at = @At("HEAD"), argsOnly = true)
	private boolean umbra$noMining(boolean attacking) {
		return attacking && !Freecam.active();
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void umbra$keepMining(boolean attacking, CallbackInfo ci) {
		if (AutoTrade.isBreaking()) {
			ci.cancel();
		}
	}

	@Inject(method = {"startUseItem", "pickBlock"}, at = @At("HEAD"), cancellable = true)
	private void umbra$noUse(CallbackInfo ci) {
		if (Freecam.active()) {
			ci.cancel();
		}
	}
}
