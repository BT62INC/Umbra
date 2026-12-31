package umbra.client.mixin;

import java.util.Optional;
import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import umbra.client.ItemGrid;

/** Shows the content of shulker boxes as a grid, in place of the five lines of text of the game. */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
	@Inject(method = "getTooltipImage", at = @At("HEAD"), cancellable = true)
	private void umbra$contentGrid(CallbackInfoReturnable<Optional<TooltipComponent>> cir) {
		TooltipComponent grid = ItemGrid.tooltip((ItemStack) (Object) this);

		if (grid != null) {
			cir.setReturnValue(Optional.of(grid));
		}
	}

	@Inject(method = "addToTooltip", at = @At("HEAD"), cancellable = true)
	private void umbra$hideContentText(DataComponentType<?> type, Item.TooltipContext context, TooltipDisplay display,
			Consumer<Component> lines, TooltipFlag flag, CallbackInfo ci) {
		if (type == DataComponents.CONTAINER && ItemGrid.tooltip((ItemStack) (Object) this) != null) {
			ci.cancel();
		}
	}
}
