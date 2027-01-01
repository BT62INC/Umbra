package umbra.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** Second interface, which stays open: every option on one page, then one page for each thing that can be adjusted. */
public final class SettingsScreen extends Screen {
	private enum Tab {
		OPTIONS, SEARCH, BLOCKS, BASES, XRAY, MOBS, PLAYERS, ITEMS, FRIENDS, COLORS, DISTANCES, LANGUAGE;

		Component label() {
			return Component.translatable("tab.umbra." + name().toLowerCase(Locale.ROOT));
		}
	}

	private static final int PADDING = 8;
	private static final int TAB_WIDTH = 76;
	private static final int TAB_HEIGHT = 16;
	private static final int TAB_GAP = 2;
	private static final int TOOLBAR_HEIGHT = 22;
	private static final int CELL_HEIGHT = 20;
	private static final int GAP = 3;
	private static final int SLIDER_HEIGHT = 32;
	private static final int BASE_HEIGHT = 36;
	private static final int BASE_WIDE_BUTTON = 52;
	private static final int BASE_DELETE_BUTTON = 16;
	private static final int KNOB_WIDTH = 6;

	private static final int PANEL_COLOR = 0xE8101018;
	private static final int BORDER_COLOR = 0xFF6A4FC8;
	private static final int OFF_COLOR = 0xFF232834;
	private static final int OFF_HOVERED_COLOR = 0xFF343C4E;
	private static final int ON_COLOR = 0xFF14663A;
	private static final int ON_HOVERED_COLOR = 0xFF1C8A4C;
	private static final int[] PRESETS = {0xFF3030, 0xFF7A00, 0xFFC814, 0xFFFF55, 0xB6FF3D, 0x30D040, 0x2EE6A8, 0x00DCFF,
			0x3080FF, 0x4040FF, 0x9B5CFF, 0xFF3DDC, 0xFF50A0, 0xC98A4A, 0xFFFFFF, 0x808080};

	/** Something to click. Coordinates are on the screen, or relative to the scrolled list. */
	private record Cell(int x, int y, int width, int height, @Nullable ItemStack icon, Component label, BooleanSupplier on, Runnable action,
			@Nullable IntSupplier color) {
		Cell(int x, int y, int width, int height, @Nullable ItemStack icon, Component label, BooleanSupplier on, Runnable action) {
			this(x, y, width, height, icon, label, on, action, null);
		}

		boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
		}
	}

	private record Header(int y, Component label) {
	}

	/** Something to choose in a long list. */
	private record Choice<T>(T value, ItemStack icon, Component label, String searchText) {
	}

	private static Tab tab = Tab.OPTIONS;
	private static BaseStore.Status shownBases = BaseStore.Status.FOUND;
	/** The search page looks at what players wear instead of storages and villagers. */
	private static boolean searchPlayers;
	private static Palette editedColor = Palette.CHESTS;

	private final List<Cell> buttons = new ArrayList<>();
	private final List<Cell> cells = new ArrayList<>();
	/** On the first page, to explain the option under the mouse. */
	private final Map<Cell, Feature> optionOfCell = new IdentityHashMap<>();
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
	private List<Choice<EntityType<?>>> mobs = List.of();
	private List<Choice<Item>> items = List.of();
	private List<Choice<Block>> blocks = List.of();
	private String filter = "";
	private int basesVersion;
	/** Its name is being typed. */
	private BaseStore.@Nullable Base named;
	/** Deleting a saved base takes a second click. */
	private BaseStore.@Nullable Base confirming;
	private @Nullable EditBox hexBox;
	private @Nullable Distance dragged;

	public SettingsScreen() {
		super(Component.translatable("menu.umbra.title"));
	}

	/** Opened by the key of the favorites as long as there are none. */
	static SettingsScreen toChooseFavorites(Minecraft client) {
		tab = Tab.OPTIONS;
		client.getToastManager().addToast(new UmbraToast(Feature.FAVORITES, Component.translatable("toast.umbra.no_favorites"), 0xFFFFFF55,
				Component.translatable("toast.umbra.no_favorites.help"), new ItemStack(Items.NETHER_STAR), 5000));
		return new SettingsScreen();
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(430, width - 16);
		int panelHeight = Math.min(250, height - 16);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		right = left + panelWidth;
		bottom = top + panelHeight;
		buttons.clear();
		cells.clear();
		headers.clear();

		for (Tab each : Tab.values()) {
			buttons.add(new Cell(left + PADDING, top + PADDING + each.ordinal() * (TAB_HEIGHT + TAB_GAP), TAB_WIDTH, TAB_HEIGHT, null, each.label(),
					() -> tab == each, () -> openTab(each)));
		}

		int toolbar = top + PADDING;
		listTop = tab == Tab.LANGUAGE ? toolbar : tab == Tab.COLORS || tab == Tab.BASES || tab == Tab.PLAYERS ? toolbar + 2 * TOOLBAR_HEIGHT : toolbar + TOOLBAR_HEIGHT;
		hexBox = null;
		dragged = null;

		switch (tab) {
			case OPTIONS -> initOptions(toolbar);
			case SEARCH -> initSearch(toolbar);
			case BLOCKS -> initBlocks(toolbar);
			case BASES -> initBases(toolbar);
			case XRAY -> initXRay(toolbar);
			case MOBS -> initMobs(toolbar);
			case ITEMS -> initItems(toolbar);
			case PLAYERS -> initPlayers(toolbar);
			case FRIENDS -> initNames(toolbar, Filters.FRIENDS, "menu.umbra.friends.help");
			case COLORS -> initColors(toolbar);
			case DISTANCES -> initDistances(toolbar);
			case LANGUAGE -> initLanguage();
		}

		scroll = Mth.clamp(scroll, 0, maxScroll());
	}

	private int contentLeft() {
		return left + PADDING + TAB_WIDTH + PADDING;
	}

	private int innerWidth() {
		return right - contentLeft() - PADDING - 4;
	}

	private void initOptions(int toolbar) {
		// Not focused from the start: the key of the panel would no longer close it.
		EditBox box = new EditBox(font, contentLeft(), toolbar, innerWidth(), CELL_HEIGHT - 2, Component.translatable("tab.umbra.search"));
		box.setHint(Component.translatable("menu.umbra.options.hint"));
		box.setValue(filter);
		box.setResponder(text -> {
			filter = text;
			scroll = 0;
			listOptions();
		});
		addRenderableWidget(box);
		listOptions();
	}

	private static boolean matches(Feature feature, String wanted) {
		return ItemSearch.normalize(feature.label().getString()).contains(wanted) || ItemSearch.normalize(feature.description().getString()).contains(wanted);
	}

	private void listOptions() {
		cells.clear();
		headers.clear();
		optionOfCell.clear();
		String wanted = ItemSearch.normalize(filter.strip());
		int columns = 3;
		int cellWidth = (innerWidth() - (columns - 1) * GAP) / columns;
		int y = 0;

		for (Category category : Category.values()) {
			boolean wholeCategory = ItemSearch.normalize(category.label().getString()).contains(wanted);
			List<Feature> features = category.features().stream().filter(feature -> wholeCategory || matches(feature, wanted)).toList();

			if (features.isEmpty()) {
				continue;
			}

			headers.add(new Header(y, category.label()));
			y += 12;

			for (int i = 0; i < features.size(); i++) {
				Feature feature = features.get(i);
				cells.add(new Cell(i % columns * (cellWidth + GAP), y + i / columns * (CELL_HEIGHT + GAP), cellWidth, CELL_HEIGHT,
						feature.icon(), feature.label(), feature::enabled, feature::toggle));
				optionOfCell.put(cells.getLast(), feature);
			}

			y += (features.size() + columns - 1) / columns * (CELL_HEIGHT + GAP) + 4;
		}

		listHeight = y;
	}

	private void initXRay(int toolbar) {
		int buttonWidth = (innerWidth() - 2 * GAP) / 3;
		buttons.add(new Cell(contentLeft(), toolbar, buttonWidth, CELL_HEIGHT - 2, Feature.XRAY.icon(), Feature.XRAY.label(),
				Feature.XRAY::enabled, Feature.XRAY::toggle));
		buttons.add(new Cell(contentLeft() + buttonWidth + GAP, toolbar, buttonWidth, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.all"), () -> false, () -> {
					XRay.HIDDEN_GROUPS.clear();
					onXRayChanged();
				}));
		buttons.add(new Cell(contentLeft() + 2 * (buttonWidth + GAP), toolbar, buttonWidth, CELL_HEIGHT - 2, null,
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
		EditBox box = new EditBox(font, contentLeft(), toolbar, innerWidth() - 2 * (clearWidth + GAP), CELL_HEIGHT - 2, Component.translatable("tab.umbra.search"));
		box.setMaxLength(60);
		box.setHint(Component.translatable(searchPlayers ? "menu.umbra.search.players.hint" : "menu.umbra.search.hint"));
		box.setValue(searchPlayers ? PlayerSearch.typed() : ItemSearch.typed());
		box.setResponder(text -> {
			scroll = 0;

			if (searchPlayers) {
				PlayerSearch.setQuery(text);
			} else {
				ItemSearch.setQuery(text);
			}
		});
		addRenderableWidget(box);
		setInitialFocus(box);
		buttons.add(new Cell(contentLeft() + innerWidth() - 2 * clearWidth - GAP, toolbar, clearWidth, CELL_HEIGHT - 2, null,
				Component.translatable("feature.umbra.players"), () -> searchPlayers, () -> {
					searchPlayers = !searchPlayers;
					scroll = 0;
					rebuildWidgets();
				}));
		buttons.add(new Cell(contentLeft() + innerWidth() - clearWidth, toolbar, clearWidth, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.clear"), () -> false, () -> box.setValue("")));
		listHeight = 0;
	}

	private void initMobs(int toolbar) {
		if (mobs.isEmpty()) {
			List<Choice<EntityType<?>>> all = new ArrayList<>();

			for (SpawnEggItem egg : SpawnEggItem.eggs()) {
				ItemStack icon = new ItemStack(egg);
				EntityType<?> type = egg.getType(icon);

				if (type != null) {
					all.add(new Choice<>(type, icon, type.getDescription(), ItemSearch.normalize(type.getDescription().getString())));
				}
			}

			all.sort(Comparator.comparing(Choice::searchText));
			mobs = all;
		}

		initChoices(toolbar, mobs, Filters.MOBS, null, Settings::save, "menu.umbra.filter.help", "menu.umbra.show_all");
	}

	private void initItems(int toolbar) {
		if (items.isEmpty()) {
			items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).map(item -> {
				ItemStack icon = new ItemStack(item);
				return new Choice<>(item, icon, icon.getHoverName(), ItemSearch.normalize(icon.getHoverName().getString()));
			}).sorted(Comparator.comparing(Choice::searchText)).toList();
		}

		initChoices(toolbar, items, Filters.ITEMS, () -> Collections.addAll(Filters.ITEMS, Filters.VALUABLES), Settings::save,
				"menu.umbra.filter.help", "menu.umbra.show_all");
	}

	private void initBlocks(int toolbar) {
		if (blocks.isEmpty()) {
			blocks = BuiltInRegistries.BLOCK.stream().filter(block -> block.asItem() instanceof BlockItem item && item.getBlock() == block)
					.map(block -> new Choice<>(block, new ItemStack(block), block.getName(), ItemSearch.normalize(block.getName().getString())))
					.sorted(Comparator.comparing(Choice::searchText)).toList();
		}

		initChoices(toolbar, blocks, Filters.BLOCKS, null, () -> {
			Settings.save();
			Filters.updateSearchedBlocks();
			HighlightTracker.INSTANCE.onLayersChanged();
		}, "menu.umbra.blocks.help", "menu.umbra.clear");
	}

	private void initBases(int toolbar) {
		int total = innerWidth() - 2 * GAP;
		int first = total * 30 / 100;
		int second = total * 40 / 100;
		buttons.add(new Cell(contentLeft(), toolbar, first, CELL_HEIGHT - 2, Feature.BASE_FINDER.icon(), Feature.BASE_FINDER.label(),
				Feature.BASE_FINDER::enabled, Feature.BASE_FINDER::toggle));
		buttons.add(new Cell(contentLeft() + first + GAP, toolbar, second, CELL_HEIGHT - 2, null, BaseFinder.sensitivity.label(), () -> false, () -> {
			BaseFinder.sensitivity = BaseFinder.sensitivity.next();
			Settings.save();
			rebuildWidgets();
		}));
		buttons.add(new Cell(contentLeft() + first + second + 2 * GAP, toolbar, total - first - second, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.structures"), () -> BaseFinder.structures, () -> {
					BaseFinder.structures = !BaseFinder.structures;
					Settings.save();
				}));
		int row = toolbar + TOOLBAR_HEIGHT;

		if (named != null) {
			BaseStore.Base base = named;
			int buttonWidth = 40;
			EditBox box = new EditBox(font, contentLeft(), row, innerWidth() - buttonWidth - GAP, CELL_HEIGHT - 2, Component.translatable("menu.umbra.bases.name"));
			box.setMaxLength(40);
			box.setHint(Component.translatable("menu.umbra.bases.name"));
			box.setValue(base.name);
			box.setResponder(text -> {
				base.name = text.strip();
				BaseStore.changed();
			});
			addRenderableWidget(box);
			setInitialFocus(box);
			buttons.add(new Cell(contentLeft() + innerWidth() - buttonWidth, row, buttonWidth, CELL_HEIGHT - 2, null, Component.literal("OK"), () -> true, this::stopNaming));
		}

		listBases();
	}

	private void stopNaming() {
		named = null;
		BaseStore.save();
		rebuildWidgets();
	}

	/** Buttons of each base; the text is drawn by {@link #drawBases}. */
	private void listBases() {
		basesVersion = BaseStore.version();
		cells.clear();

		if (named == null) {
			buttons.removeIf(button -> button.y() == top + PADDING + TOOLBAR_HEIGHT && button.x() >= contentLeft());
			int width = (innerWidth() - 2 * GAP) / 3;

			for (BaseStore.Status status : BaseStore.Status.values()) {
				buttons.add(new Cell(contentLeft() + status.ordinal() * (width + GAP), top + PADDING + TOOLBAR_HEIGHT, width, CELL_HEIGHT - 2, null,
						status.label(BaseStore.with(status).size()), () -> shownBases == status, () -> {
							shownBases = status;
							confirming = null;
							scroll = 0;
							listBases();
						}));
			}
		}

		List<BaseStore.Base> bases = BaseStore.with(shownBases);

		for (int i = 0; i < bases.size(); i++) {
			BaseStore.Base base = bases.get(i);
			int y = i * BASE_HEIGHT + (BASE_HEIGHT - 2 - 16) / 2;
			int x = innerWidth() - 3;

			if (shownBases == BaseStore.Status.DELETED) {
				baseButton(x - BASE_WIDE_BUTTON, y, BASE_WIDE_BUTTON, Component.translatable("menu.umbra.bases.restore"), () -> false,
						() -> BaseStore.setStatus(base, BaseStore.Status.FOUND));
				continue;
			}

			boolean saved = shownBases == BaseStore.Status.SAVED;
			x -= BASE_DELETE_BUTTON;
			baseButton(x, y, BASE_DELETE_BUTTON, Component.literal(confirming == base ? "?" : "✕"), () -> false, () -> {
				if (saved && confirming != base) {
					confirming = base;
				} else {
					confirming = null;
					named = named == base ? null : named;
					BaseStore.setStatus(base, BaseStore.Status.DELETED);
				}

				rebuildWidgets();
			});
			x -= BASE_WIDE_BUTTON + GAP;

			if (!saved) {
				baseButton(x, y, BASE_WIDE_BUTTON, Component.translatable("menu.umbra.bases.save"), () -> false, () -> {
					named = base;
					base.shown = true;
					BaseStore.setStatus(base, BaseStore.Status.SAVED);
					rebuildWidgets();
				});
				continue;
			}

			baseButton(x, y, BASE_WIDE_BUTTON, Component.translatable("menu.umbra.bases.rename"), () -> named == base, () -> {
				named = base;
				rebuildWidgets();
			});
			baseButton(x - BASE_WIDE_BUTTON - GAP, y, BASE_WIDE_BUTTON, Component.translatable(base.shown ? "menu.umbra.bases.visible" : "menu.umbra.bases.hidden"),
					() -> base.shown, () -> {
						base.shown = !base.shown;
						BaseStore.changed();
						BaseStore.save();
					});
		}

		listHeight = bases.size() * BASE_HEIGHT;
	}

	private void baseButton(int x, int y, int width, Component label, BooleanSupplier on, Runnable action) {
		cells.add(new Cell(x, y, width, 16, null, label, on, action));
	}

	private void drawBases(GuiGraphics graphics) {
		List<BaseStore.Base> bases = BaseStore.with(shownBases);

		if (bases.isEmpty()) {
			drawHelp(graphics, "menu.umbra.bases.help." + shownBases.name().toLowerCase(Locale.ROOT));
			return;
		}

		int wideButtons = shownBases == BaseStore.Status.SAVED ? 2 : 1;
		int textWidth = innerWidth() - 10 - wideButtons * (BASE_WIDE_BUTTON + GAP) - BASE_DELETE_BUTTON;

		for (int i = 0; i < bases.size(); i++) {
			BaseStore.Base base = bases.get(i);
			BlockPos center = BlockPos.containing(base.center());
			int y = i * BASE_HEIGHT;
			graphics.fill(0, y, innerWidth(), y + BASE_HEIGHT - 2, 0xFF1A1E28);
			String where = base.dimension == minecraft.level.dimension() ? Math.round(BaseFinder.distance(minecraft, base)) + " m" : base.dimension.identifier().getPath();
			drawTrimmed(graphics, base.title() + " - " + where, textWidth, y + 3, 0xFFFFFFFF);
			drawTrimmed(graphics, center.getX() + " " + center.getY() + " " + center.getZ(), textWidth, y + 13, 0xFF55FF55);
			String kind = base.structure == null ? BaseFinder.summary(base) : base.name.isBlank() ? "" : base.structure.label().getString();
			drawTrimmed(graphics, kind, textWidth, y + 23, 0xFFA8A8B0);
		}
	}

	private void drawTrimmed(GuiGraphics graphics, String text, int width, int y, int color) {
		graphics.drawString(font, font.plainSubstrByWidth(text, width), 4, y, color);
	}

	private void initPlayers(int toolbar) {
		int row = toolbar + TOOLBAR_HEIGHT;
		int buttonWidth = (innerWidth() - 2 * GAP) / 3;
		buttons.add(new Cell(contentLeft(), row, buttonWidth, CELL_HEIGHT - 2, null, Component.translatable("menu.umbra.players.only"),
				() -> !Filters.PLAYERS.isEmpty() && !Filters.exceptPlayers, () -> setExceptPlayers(false)));
		buttons.add(new Cell(contentLeft() + buttonWidth + GAP, row, buttonWidth, CELL_HEIGHT - 2, null, Component.translatable("menu.umbra.players.except"),
				() -> !Filters.PLAYERS.isEmpty() && Filters.exceptPlayers, () -> setExceptPlayers(true)));
		buttons.add(new Cell(contentLeft() + 2 * (buttonWidth + GAP), row, buttonWidth, CELL_HEIGHT - 2, null, Component.translatable("menu.umbra.show_all"),
				Filters.PLAYERS::isEmpty, () -> {
					Filters.PLAYERS.clear();
					Settings.save();
					rebuildWidgets();
				}));
		initNames(toolbar, Filters.PLAYERS, Filters.exceptPlayers ? "menu.umbra.players.help.except" : "menu.umbra.players.help.only");
	}

	private void setExceptPlayers(boolean except) {
		Filters.exceptPlayers = except;
		Settings.save();
		rebuildWidgets();
	}

	/** Those already chosen, then the players online. A name can also be typed. */
	private void initNames(int toolbar, Set<String> chosen, String helpKey) {
		Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		names.addAll(chosen);

		for (PlayerInfo player : minecraft.player.connection.getOnlinePlayers()) {
			if (!player.getProfile().id().equals(minecraft.player.getUUID()) && !player.getProfile().name().isBlank()) {
				names.add(player.getProfile().name());
			}
		}

		List<Choice<String>> choices = names.stream()
				.map(name -> new Choice<>(name, new ItemStack(Items.PLAYER_HEAD), Component.literal(name), ItemSearch.normalize(name))).toList();
		int buttonWidth = 62;
		EditBox box = new EditBox(font, contentLeft(), toolbar, innerWidth() - buttonWidth - GAP, CELL_HEIGHT - 2, tab.label());
		box.setHint(Component.translatable("menu.umbra.friends.hint"));
		box.setValue(filter);
		box.setResponder(text -> {
			filter = text;
			scroll = 0;
			listChoices(choices, chosen, Settings::save, helpKey);
		});
		addRenderableWidget(box);
		setInitialFocus(box);
		buttons.add(new Cell(contentLeft() + innerWidth() - buttonWidth, toolbar, buttonWidth, CELL_HEIGHT - 2, null,
				Component.translatable("menu.umbra.friends.add"), () -> false, () -> {
					if (!filter.isBlank()) {
						chosen.add(filter.strip());
						filter = "";
						Settings.save();
						rebuildWidgets();
					}
				}));
		listChoices(choices, chosen, Settings::save, helpKey);
	}

	private void drawHelp(GuiGraphics graphics, String key) {
		int y = 4;

		for (var line : font.split(Component.translatable(key), innerWidth())) {
			graphics.drawString(font, line, 1, y, 0xFFA8A8B0);
			y += 11;
		}
	}

	/** @param onChange must save */
	private <T> void initChoices(int toolbar, List<Choice<T>> choices, Set<T> chosen, @Nullable Runnable preset, Runnable onChange, String helpKey, String clearKey) {
		int buttonWidth = 62;
		int boxWidth = innerWidth() - (preset == null ? 1 : 2) * (buttonWidth + GAP);
		EditBox box = new EditBox(font, contentLeft(), toolbar, boxWidth, CELL_HEIGHT - 2, Component.translatable("tab.umbra.search"));
		box.setHint(Component.translatable("menu.umbra.filter.hint"));
		box.setValue(filter);
		box.setResponder(text -> {
			filter = text;
			scroll = 0;
			listChoices(choices, chosen, onChange, helpKey);
		});
		addRenderableWidget(box);
		setInitialFocus(box);

		if (preset != null) {
			buttons.add(new Cell(contentLeft() + boxWidth + GAP, toolbar, buttonWidth, CELL_HEIGHT - 2, null,
					Component.translatable("menu.umbra.valuables"), () -> false, () -> {
						preset.run();
						onChange.run();
						listChoices(choices, chosen, onChange, helpKey);
					}));
		}

		buttons.add(new Cell(contentLeft() + innerWidth() - buttonWidth, toolbar, buttonWidth, CELL_HEIGHT - 2, null,
				Component.translatable(clearKey), chosen::isEmpty, () -> {
					chosen.clear();
					onChange.run();
					listChoices(choices, chosen, onChange, helpKey);
				}));
		listChoices(choices, chosen, onChange, helpKey);
	}

	/** What is already chosen comes first. The order does not change under the mouse while clicking. */
	private <T> void listChoices(List<Choice<T>> choices, Set<T> chosen, Runnable onChange, String helpKey) {
		cells.clear();
		headers.clear();
		headers.add(new Header(0, Component.translatable(helpKey)));
		String wanted = ItemSearch.normalize(filter.strip());
		List<Choice<T>> shown = new ArrayList<>(choices.stream().filter(choice -> choice.searchText().contains(wanted)).toList());
		shown.sort(Comparator.comparing(choice -> !chosen.contains(choice.value())));
		int columns = 2;
		int cellWidth = (innerWidth() - GAP) / columns;

		for (int i = 0; i < shown.size(); i++) {
			Choice<T> choice = shown.get(i);
			cells.add(new Cell(i % columns * (cellWidth + GAP), 13 + i / columns * (CELL_HEIGHT + GAP), cellWidth, CELL_HEIGHT, choice.icon(), choice.label(),
					() -> chosen.contains(choice.value()), () -> {
						Filters.toggle(chosen, choice.value());
						onChange.run();
					}));
		}

		listHeight = 13 + (shown.size() + columns - 1) / columns * (CELL_HEIGHT + GAP);
	}

	/** The colour being edited at the top, the list of colours below. */
	private void initColors(int toolbar) {
		int presetWidth = innerWidth() / PRESETS.length;

		for (int i = 0; i < PRESETS.length; i++) {
			int rgb = PRESETS[i];
			buttons.add(new Cell(contentLeft() + i * presetWidth, toolbar, presetWidth - 2, CELL_HEIGHT - 2, null, Component.empty(),
					() -> false, () -> hexBox.setValue(String.format(Locale.ROOT, "#%06X", rgb)), () -> rgb));
		}

		int boxWidth = 70;
		int resetWidth = 74;
		int row = toolbar + TOOLBAR_HEIGHT;
		buttons.add(new Cell(contentLeft(), row, innerWidth() - boxWidth - resetWidth - 2 * GAP, CELL_HEIGHT - 2, null, editedColor.label(),
				() -> false, () -> { }, editedColor::rgb));
		hexBox = new EditBox(font, contentLeft() + innerWidth() - boxWidth - resetWidth - GAP, row, boxWidth, CELL_HEIGHT - 2, Component.literal("#RRGGBB"));
		hexBox.setMaxLength(7);
		hexBox.setValue(editedColor.hex());
		hexBox.setResponder(text -> {
			Integer rgb = Palette.parse(text);
			hexBox.setTextColor(rgb == null ? 0xFFFF5555 : EditBox.DEFAULT_TEXT_COLOR);

			if (rgb != null) {
				editedColor.set(rgb);
			}
		});
		addRenderableWidget(hexBox);
		buttons.add(new Cell(contentLeft() + innerWidth() - resetWidth, row, resetWidth, CELL_HEIGHT - 2, null, Component.translatable("menu.umbra.default"),
				() -> editedColor.isDefault(), () -> hexBox.setValue(String.format(Locale.ROOT, "#%06X", editedColor.defaultRgb()))));

		int columns = 2;
		int cellWidth = (innerWidth() - GAP) / columns;
		Palette[] colors = Palette.values();

		for (int i = 0; i < colors.length; i++) {
			Palette color = colors[i];
			cells.add(new Cell(i % columns * (cellWidth + GAP), i / columns * (CELL_HEIGHT + GAP), cellWidth, CELL_HEIGHT, null, color.label(),
					() -> color == editedColor, () -> {
						editedColor = color;
						rebuildWidgets();
					}, color::rgb));
		}

		listHeight = (colors.length + columns - 1) / columns * (CELL_HEIGHT + GAP);
	}

	private void initDistances(int toolbar) {
		buttons.add(new Cell(contentLeft(), toolbar, innerWidth(), CELL_HEIGHT - 2, null, Component.translatable("menu.umbra.default"), () -> false, () -> {
			for (Distance distance : Distance.values()) {
				distance.reset();
			}

			applyDistances();
		}));
		listHeight = Distance.values().length * SLIDER_HEIGHT;
	}

	private void initLanguage() {
		headers.add(new Header(0, Component.translatable("menu.umbra.language.help")));
		languageCell(0, 13, innerWidth(), UmbraLanguage.AUTO, Component.translatable("menu.umbra.language.auto"));
		int columns = 2;
		int cellWidth = (innerWidth() - GAP) / columns;
		int first = 13 + CELL_HEIGHT + GAP;
		List<UmbraLanguage.Choice> languages = UmbraLanguage.CHOICES;

		for (int i = 0; i < languages.size(); i++) {
			UmbraLanguage.Choice language = languages.get(i);
			languageCell(i % columns * (cellWidth + GAP), first + i / columns * (CELL_HEIGHT + GAP), cellWidth, language.code(), Component.literal(language.name()));
		}

		listHeight = first + (languages.size() + columns - 1) / columns * (CELL_HEIGHT + GAP);
	}

	private void languageCell(int x, int y, int width, String code, Component name) {
		cells.add(new Cell(x, y, width, CELL_HEIGHT, null, name, () -> UmbraLanguage.chosen().equals(code), () -> {
			UmbraLanguage.choose(code);
			Settings.save();
			rebuildWidgets();
		}));
	}

	private void applyDistances() {
		Settings.save();

		if (Feature.CAVES.enabled()) {
			HighlightTracker.INSTANCE.onLayersChanged();
		}
	}

	private void drawSliders(GuiGraphics graphics) {
		for (Distance distance : Distance.values()) {
			int y = distance.ordinal() * SLIDER_HEIGHT;
			Component value = distance.valueLabel();
			graphics.drawString(font, distance.label(), 1, y + 3, 0xFFFFFFFF);
			graphics.drawString(font, value, innerWidth() - font.width(value) - 1, y + 3, 0xFF55FF55);
			int knob = (innerWidth() - KNOB_WIDTH) * (distance.value() - distance.min) / (distance.max - distance.min);
			graphics.fill(0, y + 18, innerWidth(), y + 21, OFF_HOVERED_COLOR);
			graphics.fill(0, y + 18, knob, y + 21, ON_HOVERED_COLOR);
			graphics.fill(knob, y + 14, knob + KNOB_WIDTH, y + 25, distance == dragged ? 0xFFFFFFFF : 0xFFB8A8FF);
		}
	}

	private void moveSlider(double mouseX) {
		double ratio = Mth.clamp((mouseX - contentLeft() - KNOB_WIDTH / 2.0) / (innerWidth() - KNOB_WIDTH), 0, 1);
		dragged.set(dragged.min + ratio * (dragged.max - dragged.min));
	}

	private void openTab(Tab newTab) {
		applyXRay();
		filter = "";
		named = null;
		confirming = null;
		BaseStore.save();
		tab = newTab;
		scroll = 0;
		rebuildWidgets();
	}

	private int listBottom() {
		return bottom - PADDING;
	}

	private int maxScroll() {
		int content = switch (tab) {
			case SEARCH -> (searchPlayers ? PlayerSearch.found().size() : ItemSearch.found().size()) * CELL_HEIGHT;
			default -> listHeight;
		};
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

		// Bases are found while the page is open.
		if (tab == Tab.BASES && basesVersion != BaseStore.version()) {
			listBases();
		}

		// Results come and go while the list is scrolled.
		scroll = Mth.clamp(scroll, 0, maxScroll());
		int listLeft = contentLeft();
		boolean inList = mouseY >= listTop && mouseY < listBottom();
		graphics.enableScissor(listLeft, listTop, right - PADDING, listBottom());
		graphics.pose().pushMatrix();
		graphics.pose().translate(listLeft, listTop - scroll);

		for (Header header : headers) {
			graphics.drawString(font, header.label(), 1, header.y() + 2, 0xFFB8A8FF);
		}

		if (tab == Tab.BASES) {
			drawBases(graphics);
		}

		for (Cell cell : cells) {
			// The list of items is long: only draw what can be seen.
			if (cell.y() + cell.height() > scroll && cell.y() < scroll + listBottom() - listTop) {
				boolean hovered = inList && cell.contains(mouseX - listLeft, mouseY - listTop + scroll);
				drawCell(graphics, cell, hovered);

				Feature option = tab == Tab.OPTIONS ? optionOfCell.get(cell) : null;

				if (option != null && Feature.FAVORITES.contains(option)) {
					graphics.drawString(font, "★", cell.x() + cell.width() - 9, cell.y() + 1, 0xFFFFD040);
				}

				if (option != null && hovered) {
					List<FormattedCharSequence> tooltip = new ArrayList<>(font.split(option.description(), 200));
					Component favorite = Feature.FAVORITES.contains(option) ? Component.translatable("menu.umbra.favorites.remove")
							: Component.translatable("menu.umbra.favorites.add", Feature.FAVORITES.size(), Feature.MAX_FAVORITES);
					tooltip.addAll(font.split(favorite.copy().withStyle(ChatFormatting.GOLD), 200));
					graphics.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
				}
			}
		}

		if (tab == Tab.SEARCH && searchPlayers) {
			drawPlayers(graphics);
		} else if (tab == Tab.SEARCH) {
			drawResults(graphics);
		} else if (tab == Tab.DISTANCES) {
			drawSliders(graphics);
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

		if (cell.color() != null) {
			boolean plain = cell.label().getString().isEmpty();
			int size = plain ? cell.width() : cell.height();
			graphics.fill(cell.x() + 2, cell.y() + 2, cell.x() + size - 2, cell.y() + cell.height() - 2, 0xFF000000 | cell.color().getAsInt());
			graphics.drawString(font, font.plainSubstrByWidth(cell.label().getString(), cell.width() - size - 4), cell.x() + size + 2, textY, 0xFFFFFFFF);
		} else if (cell.icon() == null) {
			graphics.drawCenteredString(font, font.plainSubstrByWidth(cell.label().getString(), cell.width() - 2), cell.x() + cell.width() / 2, textY, 0xFFFFFFFF);
		} else {
			graphics.renderItem(cell.icon(), cell.x() + 2, cell.y() + (cell.height() - 16) / 2);
			graphics.drawString(font, font.plainSubstrByWidth(cell.label().getString(), cell.width() - 24), cell.x() + 21, textY, on ? 0xFFFFFFFF : 0xFFA8A8B0);
		}
	}

	private void drawPlayers(GuiGraphics graphics) {
		List<PlayerSearch.Found> results = PlayerSearch.found();

		if (results.isEmpty()) {
			drawHelp(graphics, PlayerSearch.isSearching() ? "menu.umbra.search.nothing" : "menu.umbra.search.players.help");
			return;
		}

		for (int i = 0; i < results.size(); i++) {
			PlayerSearch.Found result = results.get(i);
			int y = i * CELL_HEIGHT;
			graphics.fill(0, y, innerWidth(), y + CELL_HEIGHT - 2, OFF_COLOR);
			graphics.renderItem(result.items().getFirst(), 2, y + 1);
			graphics.drawString(font, font.plainSubstrByWidth(result.player().getGameProfile().name(), 96), 22, y + 5, 0xFFFFFFFF);
			graphics.drawString(font, Math.round(result.player().distanceTo(minecraft.player)) + " m", 122, y + 5, 0xFF55FF55);
			graphics.drawString(font, font.plainSubstrByWidth(result.text(), innerWidth() - 164), 160, y + 5, 0xFFA8A8B0);
		}
	}

	private void drawResults(GuiGraphics graphics) {
		List<ItemSearch.Found> results = ItemSearch.found();

		if (results.isEmpty()) {
			String key = ItemSearch.typed().strip().length() < 2 ? minecraft.hasSingleplayerServer() ? "menu.umbra.search.help" : "menu.umbra.search.help_server"
					: "menu.umbra.search.nothing";
			drawHelp(graphics, key);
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
			String text = result.villager() == null ? result.text() : Component.translatable("menu.umbra.search.villager", result.text()).getString();
			graphics.drawString(font, font.plainSubstrByWidth(text, 126), 22, y + 5, 0xFFFFFFFF);
			long distance = Math.round(Math.sqrt(minecraft.player.distanceToSqr(Vec3.atCenterOf(pos))));
			graphics.drawString(font, distance + " m", 152, y + 5, 0xFF55FF55);
			graphics.drawString(font, pos.getX() + " " + pos.getY() + " " + pos.getZ(), 200, y + 5, 0xFFA8A8B0);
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
				int slider = (int) (event.y() - listTop + scroll) / SLIDER_HEIGHT;

				if (tab == Tab.DISTANCES && slider < Distance.values().length && event.x() >= contentLeft() && event.x() < contentLeft() + innerWidth()) {
					dragged = Distance.values()[slider];
					moveSlider(event.x());
					return true;
				}

				for (Cell cell : cells) {
					if (cell.contains(event.x() - contentLeft(), event.y() - listTop + scroll)) {
						cell.action().run();
						return true;
					}
				}
			}
		}

		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && tab == Tab.OPTIONS && event.y() >= listTop && event.y() < listBottom()) {
			for (Cell cell : cells) {
				if (cell.contains(event.x() - contentLeft(), event.y() - listTop + scroll) && optionOfCell.containsKey(cell)) {
					optionOfCell.get(cell).toggleFavorite();
					return true;
				}
			}
		}

		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		if (dragged != null) {
			moveSlider(event.x());
			return true;
		}

		return super.mouseDragged(event, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragged != null) {
			dragged = null;
			applyDistances();
			return true;
		}

		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		scroll = Mth.clamp(scroll - (int) Math.round(vertical * CELL_HEIGHT), 0, maxScroll());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// Like the inventory: its own key closes it, except while typing.
		if (!(getFocused() instanceof EditBox) && UmbraClient.PANEL.matches(event)) {
			onClose();
			return true;
		}

		if (named != null && event.isConfirmation()) {
			stopNaming();
			return true;
		}

		return super.keyPressed(event);
	}

	@Override
	public void removed() {
		applyXRay();
		BaseStore.save();

		if (dragged != null) {
			dragged = null;
			applyDistances();
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
