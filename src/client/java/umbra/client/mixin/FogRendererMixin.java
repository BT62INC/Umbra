package umbra.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import umbra.client.Feature;

/** Clear View: no fog in the air, water, lava or powder snow. The one of the darkness effect belongs to No Darkness. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	/** Once every distance is known, and before the game (then Sodium) reads them. */
	@Inject(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;getDevice()Lcom/mojang/blaze3d/systems/GpuDevice;"))
	private void umbra$clearView(Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkness, ClientLevel level,
			CallbackInfoReturnable<Vector4f> cir, @Local FogData fog) {
		if (Feature.CLEAR_VIEW.enabled() && !(camera.entity() instanceof LivingEntity living && living.hasEffect(MobEffects.DARKNESS))) {
			fog.environmentalStart = Float.MAX_VALUE;
			fog.environmentalEnd = Float.MAX_VALUE;
			fog.renderDistanceStart = Float.MAX_VALUE;
			fog.renderDistanceEnd = Float.MAX_VALUE;
			fog.skyEnd = Float.MAX_VALUE;
			fog.cloudEnd = Float.MAX_VALUE;
		}
	}
}
