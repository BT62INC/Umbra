package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import umbra.client.Feature;

/**
 * No Darkness: fog, light and sky all ask the entity for this effect, so the client is told there is none.
 * The effect itself stays, with its icon in the inventory. The integrated server is left alone.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "hasEffect", at = @At("HEAD"), cancellable = true)
	private void umbra$noDarkness(Holder<MobEffect> effect, CallbackInfoReturnable<Boolean> cir) {
		if (umbra$hides(effect)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "getEffect", at = @At("HEAD"), cancellable = true)
	private void umbra$noDarknessInstance(Holder<MobEffect> effect, CallbackInfoReturnable<MobEffectInstance> cir) {
		if (umbra$hides(effect)) {
			cir.setReturnValue(null);
		}
	}

	private boolean umbra$hides(Holder<MobEffect> effect) {
		return effect == MobEffects.DARKNESS && Feature.NO_DARKNESS.enabled() && ((LivingEntity) (Object) this).level().isClientSide();
	}
}
