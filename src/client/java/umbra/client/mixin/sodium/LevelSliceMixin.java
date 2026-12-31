package umbra.client.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import umbra.client.XRay;

/** Sodium's counterpart of RenderSectionRegion. Its other accessors (fluids, light) all go through this method. */
@Pseudo
@Mixin(LevelSlice.class)
public abstract class LevelSliceMixin {
	@ModifyReturnValue(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
	private BlockState umbra$hideBlock(BlockState state) {
		return XRay.hides(state) ? Blocks.AIR.defaultBlockState() : state;
	}
}
