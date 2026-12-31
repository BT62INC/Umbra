package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.ScreenEffectRenderer;

import umbra.client.Feature;

/** Clear View: no flames and no water in front of the eyes. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
	@Inject(method = {"renderFire", "renderWater"}, at = @At("HEAD"), cancellable = true)
	private static void umbra$clearView(CallbackInfo ci) {
		if (Feature.CLEAR_VIEW.enabled()) {
			ci.cancel();
		}
	}
}
