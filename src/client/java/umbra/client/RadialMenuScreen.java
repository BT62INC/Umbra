package umbra.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;

/**
 * Shown while the key is held. The direction of the mouse from the centre picks an entry. A click opens a category or
 * toggles a feature, a click in the centre (or a right click) goes back. Releasing the key closes the menu, and toggles
 * the feature being aimed at if nothing was clicked for it.
 */
public final class RadialMenuScreen extends Screen {
	private static final Identifier TEXTURE = UmbraClient.id("radial_menu");
	/** In GUI pixels. */
	private static final int OUTER_RADIUS = 105;
	private static final int INNER_RADIUS = 42;
	private static final int DEAD_ZONE = 14;

	private static final int COLOR_OFF = 0xB0141820;
	private static final int COLOR_OFF_HOVERED = 0xE0465468;
	private static final int COLOR_ON = 0xC0147A3C;
	private static final int COLOR_ON_HOVERED = 0xF024B45C;

	/** Either a category or a feature. */
	private record Entry(@Nullable Category category, @Nullable Feature feature) {
		Component label() {
			return category != null ? category.label() : feature.label();
		}

		ItemStack icon() {
			return category != null ? category.icon() : feature.icon();
		}

		boolean on() {
			return category != null ? category.inUse() : feature.enabled();
		}
	}

	/** Null on the first page. */
	private @Nullable Category page;
	private List<Entry> entries = entriesOf(null);
	private @Nullable DynamicTexture texture;
	/** Entry index + 1 for each texture pixel, 0 outside the ring. */
	private byte[] entryOfPixel = new byte[0];
	/** Edge smoothing, 0 to 255. */
	private byte[] coverage = new byte[0];
	private int textureSize;
	private int paintedState = -1;
	private int hovered = -1;
	/** Set by a click, until the mouse moves to another entry: releasing the key must not toggle it a second time. */
	private int clickedEntry = -1;

	public RadialMenuScreen() {
		super(Component.translatable("menu.umbra.title"));
	}

	/** Entries of a page, clockwise from the top. */
	private static List<Entry> entriesOf(@Nullable Category page) {
		if (page != null) {
			return page.features().stream().map(feature -> new Entry(null, feature)).toList();
		}

		List<Entry> entries = new ArrayList<>();

		for (Category category : Category.values()) {
			entries.add(new Entry(category, null));
		}

		entries.add(new Entry(null, Feature.FREECAM));
		return entries;
	}

	private void openPage(@Nullable Category newPage) {
		page = newPage;
		entries = entriesOf(newPage);
		init();
	}

	@Override
	protected void init() {
		buildRing();
		paintedState = -1;
	}

	/** Computed at the real screen resolution, so that the ring is sharp at every GUI scale. */
	private void buildRing() {
		double scale = minecraft.getWindow().getGuiScale();
		textureSize = (int) Math.ceil(OUTER_RADIUS * 2 * scale) + 2;
		entryOfPixel = new byte[textureSize * textureSize];
		coverage = new byte[textureSize * textureSize];
		double center = textureSize / 2.0;
		double halfGap = 1.0 * scale;

		for (int y = 0; y < textureSize; y++) {
			for (int x = 0; x < textureSize; x++) {
				double dx = x + 0.5 - center;
				double dy = y + 0.5 - center;
				double distance = Math.sqrt(dx * dx + dy * dy);
				double inside = Math.min(OUTER_RADIUS * scale - distance, distance - INNER_RADIUS * scale);

				if (inside <= -0.5) {
					continue;
				}

				double turn = turnOf(dx, dy) * entries.size();
				int entry = (int) turn % entries.size();
				double toBorder = Math.min(turn - Math.floor(turn), Math.ceil(turn) - turn) * 2 * Math.PI / entries.size() * distance;
				double alpha = Math.min(1, Math.max(0, Math.min(inside + 0.5, toBorder - halfGap + 0.5)));
				entryOfPixel[x + y * textureSize] = (byte) (entry + 1);
				coverage[x + y * textureSize] = (byte) (alpha * 255);
			}
		}

		texture = new DynamicTexture("Umbra radial menu", textureSize, textureSize, false);
		minecraft.getTextureManager().register(TEXTURE, texture);
	}

	/** Clockwise position in [0, 1), shifted so that the first entry is centred on the top. */
	private double turnOf(double dx, double dy) {
		double turn = Math.atan2(dx, -dy) / (2 * Math.PI) + 0.5 / entries.size();
		return turn < 0 ? turn + 1 : turn >= 1 ? turn - 1 : turn;
	}

	private void paint() {
		int state = hovered + 1;

		for (Entry entry : entries) {
			state = state << 1 | (entry.on() ? 1 : 0);
		}

		if (state == paintedState || texture == null) {
			return;
		}

		paintedState = state;
		int[] colors = new int[entries.size() + 1];

		for (int i = 0; i < entries.size(); i++) {
			colors[i + 1] = entries.get(i).on() ? i == hovered ? COLOR_ON_HOVERED : COLOR_ON : i == hovered ? COLOR_OFF_HOVERED : COLOR_OFF;
		}

		NativeImage image = texture.getPixels();

		for (int y = 0; y < textureSize; y++) {
			for (int x = 0; x < textureSize; x++) {
				int color = colors[entryOfPixel[x + y * textureSize]];
				int alpha = (color >>> 24) * (coverage[x + y * textureSize] & 255) / 255;
				image.setPixel(x, y, alpha << 24 | color & 0xFFFFFF);
			}
		}

		texture.upload();
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		// No blur and no dark screen: the game stays visible.
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		keepWalking();
		updateHovered(mouseX, mouseY);
		paint();

		int centerX = width / 2;
		int centerY = height / 2;
		float scale = 1.0F / (float) minecraft.getWindow().getGuiScale();
		graphics.pose().pushMatrix();
		graphics.pose().translate(centerX, centerY);
		graphics.pose().scale(scale, scale);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, -textureSize / 2, -textureSize / 2, 0, 0, textureSize, textureSize, textureSize, textureSize);
		graphics.pose().popMatrix();

		for (int i = 0; i < entries.size(); i++) {
			double angle = 2 * Math.PI * i / entries.size();
			double radius = (OUTER_RADIUS + INNER_RADIUS) / 2.0;
			int x = centerX + (int) Math.round(Math.sin(angle) * radius);
			int y = centerY - (int) Math.round(Math.cos(angle) * radius);
			graphics.renderItem(entries.get(i).icon(), x - 8, y - 13);
			graphics.drawCenteredString(font, entries.get(i).label(), x, y + 6, 0xFFFFFFFF);
		}

		if (hovered >= 0) {
			Entry entry = entries.get(hovered);
			graphics.drawCenteredString(font, entry.label(), centerX, centerY - 10, 0xFFFFFFFF);

			if (entry.feature() != null) {
				graphics.drawCenteredString(font, Component.translatable(entry.on() ? "menu.umbra.on" : "menu.umbra.off"),
						centerX, centerY + 2, entry.on() ? 0xFF55FF55 : 0xFFFF5555);
			} else {
				graphics.drawCenteredString(font, "...", centerX, centerY + 2, 0xFFD0D0D0);
			}
		} else if (page != null) {
			graphics.drawCenteredString(font, Component.translatable("menu.umbra.back"), centerX, centerY - 4, 0xFFFFFFFF);
		}

		graphics.drawCenteredString(font, Component.translatable("menu.umbra.hint"), centerX, centerY + OUTER_RADIUS + 6, 0xFFD0D0D0);
	}

	private void updateHovered(double mouseX, double mouseY) {
		double dx = mouseX - width / 2.0;
		double dy = mouseY - height / 2.0;
		hovered = dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE ? -1 : (int) (turnOf(dx, dy) * entries.size()) % entries.size();

		if (hovered != clickedEntry) {
			clickedEntry = -1;
		}
	}

	/** Opening a screen normally releases every key: keep the player moving while choosing. */
	private void keepWalking() {
		for (KeyMapping key : new KeyMapping[] {minecraft.options.keyUp, minecraft.options.keyDown, minecraft.options.keyLeft,
				minecraft.options.keyRight, minecraft.options.keyJump}) {
			key.setDown(isHeld(key));
		}
	}

	private boolean isHeld(KeyMapping mapping) {
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);

		return switch (key.getType()) {
			case KEYSYM -> key.getValue() != InputConstants.UNKNOWN.getValue() && InputConstants.isKeyDown(minecraft.getWindow(), key.getValue());
			case MOUSE -> GLFW.glfwGetMouseButton(minecraft.getWindow().handle(), key.getValue()) == GLFW.GLFW_PRESS;
			default -> false;
		};
	}

	@Override
	public void tick() {
		// The key can be released before the menu has opened: no release event then.
		if (KeyBindingHelper.getBoundKeyOf(UmbraClient.MENU).getType() != InputConstants.Type.SCANCODE && !isHeld(UmbraClient.MENU)) {
			choose();
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			onClose();
		}

		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (UmbraClient.MENU.matches(event)) {
			choose();
		}

		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		updateHovered(event.x(), event.y());

		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT || event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && hovered < 0) {
			if (page != null) {
				openPage(null);
			}
		} else if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			Entry entry = entries.get(hovered);

			if (entry.feature() != null) {
				entry.feature().toggle();
			} else {
				openPage(entry.category());
			}
		}

		// After changing page, the mouse is already over an entry without having chosen it.
		updateHovered(event.x(), event.y());
		clickedEntry = hovered;

		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (UmbraClient.MENU.matchesMouse(event)) {
			choose();
		}

		return true;
	}

	private void choose() {
		if (minecraft.screen != this) {
			return;
		}

		updateHovered(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
		Feature choice = hovered < 0 || hovered == clickedEntry ? null : entries.get(hovered).feature();
		onClose();

		if (choice != null) {
			choice.toggle();
		}
	}

	@Override
	public void removed() {
		minecraft.getTextureManager().release(TEXTURE);
		texture = null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
