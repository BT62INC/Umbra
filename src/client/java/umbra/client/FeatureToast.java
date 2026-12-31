package umbra.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Same look as an advancement, in the top right corner. */
final class FeatureToast implements Toast {
	private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("toast/advancement");
	private static final long DISPLAY_TIME_MS = 2500;

	private final Feature feature;
	private boolean on;
	private boolean changed;
	private long shownSince;
	private Visibility visibility = Visibility.SHOW;

	private FeatureToast(Feature feature) {
		this.feature = feature;
		this.on = feature.enabled();
	}

	/** Switching the same thing again updates its toast instead of stacking another one. */
	static void show(ToastManager toasts, Feature feature) {
		FeatureToast current = toasts.getToast(FeatureToast.class, feature);

		if (current != null && current.visibility == Visibility.SHOW) {
			current.on = feature.enabled();
			current.changed = true;
		} else {
			toasts.addToast(new FeatureToast(feature));
		}
	}

	@Override
	public Object getToken() {
		return feature;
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

		visibility = visibleTime - shownSince >= DISPLAY_TIME_MS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
	}

	@Override
	public void render(GuiGraphics graphics, Font font, long visibleTime) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, width(), height());
		graphics.drawString(font, Component.translatable(on ? "toast.umbra.on" : "toast.umbra.off"), 30, 7, on ? 0xFF55FF55 : 0xFFFF5555, false);
		graphics.drawString(font, feature.label(), 30, 18, 0xFFFFFFFF, false);
		graphics.renderFakeItem(feature.icon(), 8, 8);
	}
}
