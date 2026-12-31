package umbra.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import umbra.client.XRay;

/** What the chunk builder sees of the world. The real world is untouched. */
@Mixin(RenderSectionRegion.class)
public abstract class RenderSectionRegionMixin {
	@ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
	private BlockState umbra$hideBlock(BlockState state) {
		return XRay.hides(state) ? Blocks.AIR.defaultBlockState() : state;
	}

	@ModifyReturnValue(method = "getFluidState", at = @At("RETURN"))
	private FluidState umbra$hideFluid(FluidState state, BlockPos pos) {
		return XRay.active() ? Fluids.EMPTY.defaultFluidState() : state;
	}
}
