package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import umbra.client.Feature;

/** Invisible players and mobs are drawn see-through, as the game does for team mates. Not armor stands: servers hide many on purpose. */
@Mixin(Entity.class)
public abstract class EntityMixin {
	@Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
	private void umbra$showInvisible(Player viewer, CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;

		if (Feature.INVISIBLES.enabled() && (self instanceof Player || self instanceof Mob) && self.level().isClientSide()) {
			cir.setReturnValue(false);
		}
	}
}
