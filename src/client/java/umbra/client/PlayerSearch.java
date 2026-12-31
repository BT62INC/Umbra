package umbra.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Finds the players wearing or holding something, by its name or its enchantments. What is in their inventory is never sent. */
final class PlayerSearch {
	private static final int REFRESH_TICKS = 10;
	private static final int LABEL_ITEMS = 2;

	record Found(AbstractClientPlayer player, List<ItemStack> items) {
		String text() {
			return items.stream().map(stack -> stack.getHoverName().getString()).collect(Collectors.joining(", "));
		}
	}

	private static String typed = "";
	/** Any of them is enough. */
	private static List<ItemSearch.Query> queries = List.of();
	private static List<Found> found = List.of();
	private static int refreshIn;

	private PlayerSearch() {
	}

	static String typed() {
		return typed;
	}

	/** Nearest first. */
	static List<Found> found() {
		return found;
	}

	/** Several things can be separated by commas. */
	static void setQuery(String text) {
		typed = text;
		found = List.of();
		refreshIn = 0;
		List<ItemSearch.Query> wanted = new ArrayList<>();

		for (String part : text.split(",")) {
			ItemSearch.Query query = ItemSearch.parse(part);

			if (query != null) {
				wanted.add(query);
			}
		}

		queries = wanted;
	}

	static boolean isSearching() {
		return !queries.isEmpty();
	}

	static void tick(Minecraft client) {
		if (client.level == null || client.player == null) {
			if (!typed.isEmpty()) {
				setQuery("");
			}

			found = List.of();
			return;
		}

		if (queries.isEmpty() || refreshIn-- > 0) {
			return;
		}

		refreshIn = REFRESH_TICKS;
		List<Found> results = new ArrayList<>();

		for (AbstractClientPlayer player : client.level.players()) {
			if (player == client.player || player.isSpectator()) {
				continue;
			}

			List<ItemStack> items = new ArrayList<>();

			for (EquipmentSlot slot : EquipmentSlot.VALUES) {
				ItemStack stack = player.getItemBySlot(slot);

				if (queries.stream().anyMatch(query -> query.matches(stack))) {
					items.add(stack.copy());
				}
			}

			if (!items.isEmpty()) {
				results.add(new Found(player, items));
			}
		}

		results.sort(Comparator.comparingDouble(result -> result.player().distanceToSqr(client.player)));
		found = results;
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int color = Palette.SEARCH.rgb();

		for (Found result : found) {
			if (!result.player().isRemoved()) {
				Vec3 center = EntityHighlights.addBox(result.player(), partialTick, camera, quads, lines, color).getCenter();
				ItemSearch.addTracer(lines, client.gameRenderer.getMainCamera().forwardVector(), (float) center.x, (float) center.y, (float) center.z, color);
			}
		}
	}

	static void renderLabels(Minecraft client, GuiGraphics graphics, float partialTick) {
		for (Found result : found) {
			AbstractClientPlayer player = result.player();

			if (!player.isRemoved()) {
				// Above the lines of the tracker and of the health.
				Vec3 head = player.getPosition(partialTick).add(0, player.getBbHeight() + 0.5, 0);
				String more = result.items().size() > LABEL_ITEMS ? " +" + (result.items().size() - LABEL_ITEMS) : "";
				EntityHighlights.drawAt(client, graphics, head, new Found(player, result.items().subList(0, Math.min(LABEL_ITEMS, result.items().size()))).text() + more,
						Palette.SEARCH.rgb(), -19);
			}
		}
	}
}
