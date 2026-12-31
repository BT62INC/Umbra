package umbra.client;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Which plants are ready to harvest. */
final class Crops {
	private Crops() {
	}

	static boolean isRipe(BlockState state) {
		Block block = state.getBlock();

		if (block instanceof CropBlock crop) {
			return crop.isMaxAge(state);
		} else if (block instanceof NetherWartBlock) {
			return state.getValue(NetherWartBlock.AGE) == NetherWartBlock.MAX_AGE;
		} else if (block instanceof CocoaBlock) {
			return state.getValue(CocoaBlock.AGE) == CocoaBlock.MAX_AGE;
		} else if (block instanceof SweetBerryBushBlock) {
			return state.getValue(SweetBerryBushBlock.AGE) == SweetBerryBushBlock.MAX_AGE;
		} else if (block instanceof PitcherCropBlock) {
			return state.getValue(PitcherCropBlock.AGE) == PitcherCropBlock.MAX_AGE && state.getValue(PitcherCropBlock.HALF) == DoubleBlockHalf.LOWER;
		}

		return block == Blocks.MELON || block == Blocks.PUMPKIN;
	}
}
