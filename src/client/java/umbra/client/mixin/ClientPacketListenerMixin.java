package umbra.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;

import umbra.client.AutoOpen;
import umbra.client.AutoTrade;

/** Keeps the storages opened by {@link AutoOpen}, and the menus of {@link AutoTrade} behind another screen, off the screen. Both points are on the main thread. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handleOpenScreen", cancellable = true, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/MenuScreens;create(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;ILnet/minecraft/network/chat/Component;)V"))
	private void umbra$hideScreen(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
		if (AutoTrade.onMenuOpened(packet.getType(), packet.getContainerId()) || AutoOpen.onMenuOpened(packet.getType(), packet.getContainerId())) {
			ci.cancel();
		}
	}

	@Inject(method = "handleContainerContent", at = @At("TAIL"))
	private void umbra$readContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
		AutoOpen.onMenuContent(packet.containerId());
	}
}
