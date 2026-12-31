package umbra.client;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Experimental: uses the ominous key in hand on the vault being looked at when it shows a heavy core. In the game's own code
 * the loot is drawn apart from the item on show, so this is not expected to change the odds.
 */
final class AutoVault {
	/** Already clicked for the item on show: one click each time it appears. */
	private static @Nullable BlockPos clicked;

	private AutoVault() {
	}

	static void tick(Minecraft client) {
		BlockHitResult hit = Feature.AUTO_VAULT.enabled() ? showingHeavyCore(client) : null;

		if (hit == null) {
			clicked = null;
			return;
		}

		InteractionHand hand = client.player.getMainHandItem().is(Items.OMINOUS_TRIAL_KEY) ? InteractionHand.MAIN_HAND
				: client.player.getOffhandItem().is(Items.OMINOUS_TRIAL_KEY) ? InteractionHand.OFF_HAND : null;

		// While sneaking, the key is not used on the block.
		if (hand == null || hit.getBlockPos().equals(clicked) || client.screen != null || Freecam.active() || client.player.isSpectator()
				|| client.player.isSecondaryUseActive() || client.player.isUsingItem() || client.gameMode.isDestroying()) {
			return;
		}

		clicked = hit.getBlockPos().immutable();

		if (client.gameMode.useItemOn(client.player, hand, hit).consumesAction()) {
			client.player.swing(hand);
		}
	}

	private static @Nullable BlockHitResult showingHeavyCore(Minecraft client) {
		if (client.level == null || client.player == null || !(client.hitResult instanceof BlockHitResult hit)
				|| !(client.level.getBlockEntity(hit.getBlockPos()) instanceof VaultBlockEntity vault)) {
			return null;
		}

		// Once unlocked, it shows what comes out.
		BlockState state = client.level.getBlockState(hit.getBlockPos());
		return state.getBlock() instanceof VaultBlock && state.getValue(VaultBlock.STATE) == VaultState.ACTIVE
				&& vault.getSharedData().getDisplayItem().is(Items.HEAVY_CORE) ? hit : null;
	}
}
