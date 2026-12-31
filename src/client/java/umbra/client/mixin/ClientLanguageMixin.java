package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.resources.language.ClientLanguage;

import umbra.client.UmbraLanguage;

/** The texts of this mod can be in another language than the game. */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
	@Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
	private void umbra$chosenLanguage(String key, String fallback, CallbackInfoReturnable<String> cir) {
		String text = UmbraLanguage.get(key);

		if (text != null) {
			cir.setReturnValue(text);
		}
	}
}
