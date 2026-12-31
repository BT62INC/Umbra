package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.Gui;

import umbra.client.Feature;

/** Clear View: no carved pumpkin and no frost on the screen. */
@Mixin(Gui.class)
public abstract class GuiMixin {
	@Inject(method = "renderTextureOverlay", at = @At("HEAD"), cancellable = true)
	private void umbra$clearView(CallbackInfo ci) {
		if (Feature.CLEAR_VIEW.enabled()) {
			ci.cancel();
		}
	}
}
