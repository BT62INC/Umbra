package umbra.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Second interface, which stays open: every option on one page, the blocks shown by the X-Ray, and the item search. */
public final class SettingsScreen extends Screen {
	private enum Tab {
		OPTIONS, XRAY, SEARCH;

		Component label() {
			return Component.translatable("tab.umbra." + name().toLowerCase(java.util.Locale.ROOT));
		}
	}

	private static final int PADDING = 8;
	private static final int TAB_HEIGHT = 18;
	private static final int TOOLBAR_HEIGHT = 22;
	private static final int CELL_HEIGHT = 20;
	private static final int GAP = 3;

	private static final int PANEL_COLOR = 0xE8101018;
	private static final int BORDER_COLOR = 0xFF6A4FC8;
	private static final int OFF_COLOR = 0xFF232834;
	private static final int OFF_HOVERED_COLOR = 0xFF343C4E;
	private static final int ON_COLOR = 0xFF14663A;
	private static final int ON_HOVERED_COLOR = 0xFF1C8A4C;

	/** Something to click. Coordinates are on the screen, or relative to the scrolled list. */
	private record Cell(int x, int y, int width, int height, @Nullable ItemStack icon, Component label, BooleanSupplier on, Runnable action) {
		boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
		}
	}

	private record Header(int y, Component label) {
	}

	private static Tab tab = Tab.OPTIONS;

	private final List<Cell> buttons = new ArrayList<>();
	private final List<Cell> cells = new ArrayList<>();
	private final List<Header> headers = new ArrayList<>();
	private int left;
	private int top;
	private int right;
	private int bottom;
	private int listTop;
	private int listHeight;
	private int scroll;
	/** Rebuilding every chunk takes a while: done once, when leaving the page. */
	private boolean xrayChanged;

	public SettingsScreen() {
		super(Component.translatable("menu.umbra.title"));
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(360, width - 16);
		int panelHeight = Math.min(250, height - 16);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		right = left + panelWidth;
		bottom = top + panelHeight;
		buttons.clear();
		cells.clear();
		headers.clear();

		int tabWidth = (panelWidth - 2 * PADDING - 2 * GAP) / 3;

		for (Tab each : Tab.values()) {
			buttons.add(new Cell(left + PADDING + each.ordinal() * (tabWidth + GAP), top + PADDING, tabWidth, TAB_HEIGHT, null, each.label(),
					() -> tab == each, () -> openTab(each)));
		}

		int toolbar = top + PADDING + TAB_HEIGHT + GAP + 2;
		listTop = tab == Tab.OPTIONS ? toolbar : toolbar + TOOLBAR_HEIGHT;

		switch (tab) {
			case OPTIONS -> initOptions();
			case XRAY -> initXRay(toolbar);
			case SEARCH -> initSearch(toolbar);
		}

		scroll = Mth.clamp(scroll, 0, maxScroll());
	}

	private int innerWidth() {
		return right - left - 2 * PADDING - 4;
	}

	private void initOptions() {
		int columns = 3;
		int cellWidth = (innerWidth() - (columns - 1) * GAP) / columns;
		int y = 0;

		for (Category category : Category.values()) {
			headers.add(new Header(y, category.label()));
			y += 12;
			List<Feature> features = category.features();

			for (int i = 0; i < features.size(); i++) {
				Feature feature = features.get(i);
				cells.add(new Cell(i % columns * (cellWidth + GAP), y + i / columns * (CELL_HEIGHT + GAP), cellWidth, CELL_HEIGHT,
						feature.icon(), feature.label(), feature::enabled, feature::toggle));
			}

			y += (features.size() + columns - 1) / columns * (CELL_HEIGHT + GAP) + 4;
		}

		listHeight = y;
	}

	private void initXRay(int toolbar) {
		int buttonWidth = (innerWidth() - 2 * GAP) / 3;
		buttons.add(new Cell(left + PADDING, toolbar, buttonWidth, CELL_HEIGHT - 2, Feature.XRAY.icon(), Feature.XRAY.label(),
				Feature.XRAY::enabled, Feature.XRAY::toggle));
		buttons.add(new Cell(left + PADDING + buttonWidth + GAP, toolbar, buttonWidth, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.all"), () -> false, () -> {
					XRay.HIDDEN_GROUPS.clear();
					onXRayChanged();
				}));
		buttons.add(new Cell(left + PADDING + 2 * (buttonWidth + GAP), toolbar, buttonWidth, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.none"), () -> false, () -> {
					XRay.groups().forEach(group -> XRay.HIDDEN_GROUPS.add(group.id()));
					onXRayChanged();
				}));

		int columns = 2;
		int cellWidth = (innerWidth() - GAP) / columns;
		List<XRay.Group> groups = XRay.groups();

		for (int i = 0; i < groups.size(); i++) {
			XRay.Group group = groups.get(i);
			cells.add(new Cell(i % columns * (cellWidth + GAP), i / columns * (CELL_HEIGHT + GAP), cellWidth, CELL_HEIGHT,
					new ItemStack(group.blocks().getFirst()), group.blocks().getFirst().getName(), group::shown, () -> {
						if (!XRay.HIDDEN_GROUPS.remove(group.id())) {
							XRay.HIDDEN_GROUPS.add(group.id());
						}

						onXRayChanged();
					}));
		}

		listHeight = (groups.size() + columns - 1) / columns * (CELL_HEIGHT + GAP);
	}

	private void onXRayChanged() {
		xrayChanged = true;
		Settings.save();
	}

	private void applyXRay() {
		if (xrayChanged) {
			xrayChanged = false;

			if (Feature.XRAY.enabled()) {
				XRay.refresh();
			}
		}
	}

	private void initSearch(int toolbar) {
		int clearWidth = 60;
		EditBox box = new EditBox(font, left + PADDING, toolbar, innerWidth() - clearWidth - GAP, CELL_HEIGHT - 2, Component.translatable("tab.umbra.search"));
		box.setMaxLength(60);
		box.setHint(Component.translatable("menu.umbra.search.hint"));
		box.setValue(ItemSearch.typed());
		box.setResponder(text -> {
			scroll = 0;
			ItemSearch.setQuery(text);
		});
		addRenderableWidget(box);
		setInitialFocus(box);
		buttons.add(new Cell(left + PADDING + innerWidth() - clearWidth, toolbar, clearWidth, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.clear"), () -> false, () -> box.setValue("")));
		listHeight = 0;
	}

	private void openTab(Tab newTab) {
		applyXRay();
		tab = newTab;
		scroll = 0;
		rebuildWidgets();
	}

	private int listBottom() {
		return bottom - PADDING;
	}

	private int maxScroll() {
		int content = tab == Tab.SEARCH ? ItemSearch.found().size() * CELL_HEIGHT : listHeight;
		return Math.max(0, content - (listBottom() - listTop));
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		// No blur: the effect of the options stays visible around the panel.
		graphics.fill(left, top, right, bottom, PANEL_COLOR);
		graphics.renderOutline(left, top, right - left, bottom - top, BORDER_COLOR);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		buttons.forEach(button -> drawCell(graphics, button, button.contains(mouseX, mouseY)));

		// Results come and go while the list is scrolled.
		scroll = Mth.clamp(scroll, 0, maxScroll());
		int listLeft = left + PADDING;
		boolean inList = mouseY >= listTop && mouseY < listBottom();
		graphics.enableScissor(listLeft, listTop, right - PADDING, listBottom());
		graphics.pose().pushMatrix();
		graphics.pose().translate(listLeft, listTop - scroll);

		for (Header header : headers) {
			graphics.drawString(font, header.label(), 1, header.y() + 2, 0xFFB8A8FF);
		}

		for (Cell cell : cells) {
			drawCell(graphics, cell, inList && cell.contains(mouseX - listLeft, mouseY - listTop + scroll));
		}

		if (tab == Tab.SEARCH) {
			drawResults(graphics);
		}

		graphics.pose().popMatrix();
		graphics.disableScissor();
		drawScrollBar(graphics);
	}

	private void drawCell(GuiGraphics graphics, Cell cell, boolean hovered) {
		boolean on = cell.on().getAsBoolean();
		graphics.fill(cell.x(), cell.y(), cell.x() + cell.width(), cell.y() + cell.height(),
				on ? hovered ? ON_HOVERED_COLOR : ON_COLOR : hovered ? OFF_HOVERED_COLOR : OFF_COLOR);
		int textY = cell.y() + (cell.height() - 8) / 2;

		if (cell.icon() == null) {
			graphics.drawCenteredString(font, cell.label(), cell.x() + cell.width() / 2, textY, 0xFFFFFFFF);
		} else {
			graphics.renderItem(cell.icon(), cell.x() + 2, cell.y() + (cell.height() - 16) / 2);
			graphics.drawString(font, font.plainSubstrByWidth(cell.label().getString(), cell.width() - 24), cell.x() + 21, textY, on ? 0xFFFFFFFF : 0xFFA8A8B0);
		}
	}

	private void drawResults(GuiGraphics graphics) {
		List<ItemSearch.Found> results = ItemSearch.found();

		if (results.isEmpty()) {
			String key = ItemSearch.typed().strip().length() < 2 ? minecraft.hasSingleplayerServer() ? "menu.umbra.search.help" : "menu.umbra.search.help_server"
					: "menu.umbra.search.nothing";
			int y = 4;

			for (var line : font.split(Component.translatable(key), innerWidth())) {
				graphics.drawString(font, line, 1, y, 0xFFA8A8B0);
				y += 11;
			}

			return;
		}

		int first = scroll / CELL_HEIGHT;
		int last = Math.min(results.size() - 1, (scroll + listBottom() - listTop) / CELL_HEIGHT);

		for (int i = first; i <= last; i++) {
			ItemSearch.Found result = results.get(i);
			BlockPos pos = result.pos();
			int y = i * CELL_HEIGHT;
			graphics.fill(0, y, innerWidth(), y + CELL_HEIGHT - 2, OFF_COLOR);
			graphics.renderItem(result.icon(), 2, y + 1);
			graphics.drawString(font, "x" + result.count(), 22, y + 5, 0xFFFFFFFF);
			long distance = Math.round(Math.sqrt(minecraft.player.distanceToSqr(Vec3.atCenterOf(pos))));
			graphics.drawString(font, distance + " m", 70, y + 5, 0xFF55FF55);
			graphics.drawString(font, pos.getX() + " " + pos.getY() + " " + pos.getZ(), 120, y + 5, 0xFFA8A8B0);
		}
	}

	private void drawScrollBar(GuiGraphics graphics) {
		int max = maxScroll();

		if (max > 0) {
			int visible = listBottom() - listTop;
			int size = Math.max(12, visible * visible / (visible + max));
			int y = listTop + (visible - size) * scroll / max;
			graphics.fill(right - PADDING - 2, listTop, right - PADDING, listBottom(), 0xFF232834);
			graphics.fill(right - PADDING - 2, y, right - PADDING, y + size, BORDER_COLOR);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			for (Cell button : buttons) {
				if (button.contains(event.x(), event.y())) {
					button.action().run();
					return true;
				}
			}

			if (event.y() >= listTop && event.y() < listBottom()) {
				for (Cell cell : cells) {
					if (cell.contains(event.x() - left - PADDING, event.y() - listTop + scroll)) {
						cell.action().run();
						return true;
					}
				}
			}
		}

		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		scroll = Mth.clamp(scroll - (int) Math.round(vertical * CELL_HEIGHT), 0, maxScroll());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Like the inventory: its own key closes it, except while typing.
		if (tab != Tab.SEARCH && UmbraClient.PANEL.matches(event)) {
			onClose();
			return true;
		}

		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		applyXRay();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
