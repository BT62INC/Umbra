package umbra.client.mixin;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;

import umbra.client.Feature;

/** Clear View: blindness neither closes in nor blackens the horizon. */
@Mixin(MobEffectFogEnvironment.class)
public abstract class MobEffectFogEnvironmentMixin {
	@Inject(method = "isApplicable", at = @At("HEAD"), cancellable = true)
	private void umbra$noBlindness(@Nullable FogType type, Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof BlindnessFogEnvironment && Feature.CLEAR_VIEW.enabled()) {
			cir.setReturnValue(false);
		}
	}
}
