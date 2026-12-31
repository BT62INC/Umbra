package umbra.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Same look as an advancement, in the top right corner. */
final class UmbraToast implements Toast {
	private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("toast/advancement");

	private final Object token;
	private final Component text;
	private final ItemStack icon;
	private final long displayTimeMs;
	private Component title;
	private int titleColor;
	private boolean changed;
	private long shownSince;
	private Visibility visibility = Visibility.SHOW;

	UmbraToast(Object token, Component title, int titleColor, Component text, ItemStack icon, long displayTimeMs) {
		this.token = token;
		this.title = title;
		this.titleColor = titleColor;
		this.text = text;
		this.icon = icon;
		this.displayTimeMs = displayTimeMs;
	}

	/** Switching the same thing again updates its toast instead of stacking another one. */
	static void show(ToastManager toasts, Feature feature) {
		Component title = Component.translatable(feature.enabled() ? "toast.umbra.on" : "toast.umbra.off");
		int titleColor = feature.enabled() ? 0xFF55FF55 : 0xFFFF5555;
		UmbraToast current = toasts.getToast(UmbraToast.class, feature);

		if (current != null && current.visibility == Visibility.SHOW) {
			current.title = title;
			current.titleColor = titleColor;
			current.changed = true;
		} else {
			toasts.addToast(new UmbraToast(feature, title, titleColor, feature.label(), feature.icon(), 2500));
		}
	}

	@Override
	public Object getToken() {
		return token;
	}

	@Override
	public Visibility getWantedVisibility() {
		return visibility;
	}

	@Override
	public void update(ToastManager toasts, long visibleTime) {
		if (changed) {
			changed = false;
			shownSince = visibleTime;
		}

		visibility = visibleTime - shownSince >= displayTimeMs * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
	}

	@Override
	public void render(GuiGraphics graphics, Font font, long visibleTime) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, width(), height());
		graphics.drawString(font, title, 30, 7, titleColor, false);
		graphics.drawString(font, text, 30, 18, 0xFFFFFFFF, false);
		graphics.renderFakeItem(icon, 8, 8);
	}
}
