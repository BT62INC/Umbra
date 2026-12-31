package umbra.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.renderer.LightTexture;

import umbra.client.Feature;

/** Fullbright: every light level becomes white. The game redraws its own colours at the next tick once it is off. */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
	@Shadow
	@Final
	private GpuTexture texture;
	@Shadow
	private boolean updateLightTexture;

	@Inject(method = "updateLightTexture", at = @At("HEAD"), cancellable = true)
	private void umbra$fullbright(float partialTick, CallbackInfo ci) {
		if (Feature.FULLBRIGHT.enabled()) {
			if (updateLightTexture) {
				updateLightTexture = false;
				RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, -1);
			}

			ci.cancel();
		}
	}
}
