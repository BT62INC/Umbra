package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import umbra.client.Feature;
import umbra.client.XRay;

/** Ores buried in stone receive no light: draw them fully lit during X-Ray. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	/** Clear View: blindness does not hide the sky. */
	@Inject(method = "doesMobEffectBlockSky", at = @At("HEAD"), cancellable = true)
	private void umbra$keepSky(Camera camera, CallbackInfoReturnable<Boolean> cir) {
		if (Feature.CLEAR_VIEW.enabled() && !(camera.entity() instanceof LivingEntity living && living.hasEffect(MobEffects.DARKNESS))) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "getLightColor(Lnet/minecraft/client/renderer/LevelRenderer$BrightnessGetter;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
			at = @At("HEAD"), cancellable = true)
	private static void umbra$fullBright(LevelRenderer.BrightnessGetter brightness, BlockAndTintGetter level, BlockState state, BlockPos pos,
			CallbackInfoReturnable<Integer> cir) {
		if (XRay.active()) {
			cir.setReturnValue(LightTexture.FULL_BRIGHT);
		}
	}
}
