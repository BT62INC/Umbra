package umbra.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import umbra.client.mixin.AbstractVillagerAccessor;

/**
 * Finds the storages holding an item and the villagers selling it. In singleplayer, everything in the loaded chunks is read. On a server, only those
 * whose content has already been seen are known.
 */
final class ItemSearch {
	private static final int REFRESH_TICKS = 40;

	/** @param villager null for a storage */
	record Found(BlockPos pos, @Nullable UUID villager, ItemStack icon, String text) {
	}

	/** Items are compared by identity, the texts only matter for named items and enchanted books. */
	record Query(String text, Set<Item> items) {
		boolean matches(ItemStack stack) {
			if (stack.isEmpty()) {
				return false;
			} else if (items.contains(stack.getItem())) {
				return true;
			}

			Component customName = stack.get(DataComponents.CUSTOM_NAME);

			if (customName != null && normalize(customName.getString()).contains(text)) {
				return true;
			}

			return matches(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY))
					|| matches(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
		}

		private boolean matches(ItemEnchantments enchantments) {
			for (var enchantment : enchantments.entrySet()) {
				// The English name works in every language, as for items.
				String id = enchantment.getKey().unwrapKey().map(key -> key.identifier().getPath().replace('_', ' ')).orElse("");

				if (id.contains(text) || normalize(Enchantment.getFullname(enchantment.getKey(), enchantment.getIntValue()).getString()).contains(text)) {
					return true;
				}
			}

			return false;
		}
	}

	private static String typed = "";
	private static @Nullable Query query;
	private static List<Found> found = List.of();
	private static @Nullable ClientLevel level;
	private static int refreshIn;

	private ItemSearch() {
	}

	static String typed() {
		return typed;
	}

	/** Nearest first. */
	static List<Found> found() {
		return found;
	}

	static void setQuery(String text) {
		typed = text;
		found = List.of();
		refreshIn = 0;
		query = parse(text);
	}

	/** Null when the text is too short. */
	static @Nullable Query parse(String text) {
		String wanted = normalize(text.strip());

		// A single letter would match almost everything.
		if (wanted.length() < 2) {
			return null;
		}

		Set<Item> items = Collections.newSetFromMap(new IdentityHashMap<>());

		for (Item item : BuiltInRegistries.ITEM) {
			if (normalize(new ItemStack(item).getHoverName().getString()).contains(wanted)
					|| BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', ' ').contains(wanted)) {
				items.add(item);
			}
		}

		return new Query(wanted, items);
	}

	/** Lower case, without accents. */
	static String normalize(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
	}

	static void tick(Minecraft client) {
		if (level != client.level) {
			level = client.level;
			found = List.of();
			refreshIn = 0;

			// Kept through a portal, forgotten when leaving the world.
			if (level == null) {
				setQuery("");
			}
		}

		Query wanted = query;

		if (wanted == null || level == null || client.player == null || refreshIn-- > 0) {
			return;
		}

		refreshIn = REFRESH_TICKS;
		IntegratedServer server = client.getSingleplayerServer();

		if (server == null) {
			publish(client, searchSeen(level, wanted));
			return;
		}

		var dimension = level.dimension();
		ChunkPos center = client.player.chunkPosition();
		int radius = client.options.getEffectiveRenderDistance();
		server.execute(() -> {
			ServerLevel serverLevel = server.getLevel(dimension);
			List<Found> results = serverLevel == null ? List.of() : searchWorld(serverLevel, center, radius, wanted);
			client.execute(() -> {
				if (query == wanted && client.player != null) {
					publish(client, results);
				}
			});
		});
	}

	private static void publish(Minecraft client, List<Found> results) {
		List<Found> sorted = new ArrayList<>(results);
		sorted.sort(Comparator.comparingDouble(result -> client.player.distanceToSqr(Vec3.atCenterOf(result.pos()))));
		found = sorted;
	}

	private static List<Found> searchSeen(ClientLevel level, Query wanted) {
		List<Found> results = new ArrayList<>();
		SeenMenus.forEachBlock((pos, items) -> {
			// Skips storages that have been broken since.
			if (pos.dimension() == level.dimension() && (!level.isLoaded(pos.pos()) || level.getBlockEntity(pos.pos()) instanceof Container)) {
				addMatch(results, pos.pos(), items, wanted);
			}
		});
		SeenMenus.forEachVillager((id, trades) -> {
			Entity villager = level.getEntity(id);

			// Without the entity, its position is unknown.
			if (villager != null) {
				addMatch(results, villager, trades, wanted);
			}
		});
		return results;
	}

	/** On the server thread. */
	private static List<Found> searchWorld(ServerLevel level, ChunkPos center, int radius, Query wanted) {
		List<Found> results = new ArrayList<>();

		for (int x = center.x - radius; x <= center.x + radius; x++) {
			for (int z = center.z - radius; z <= center.z + radius; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);

				if (chunk == null) {
					continue;
				}

				for (var entry : chunk.getBlockEntities().entrySet()) {
					// Reading a container that still has a loot table would generate its loot.
					if (entry.getValue() instanceof Container container
							&& !(container instanceof RandomizableContainer random && random.getLootTable() != null)) {
						List<ItemStack> items = new ArrayList<>();

						for (int slot = 0; slot < container.getContainerSize(); slot++) {
							items.add(container.getItem(slot));
						}

						addMatch(results, entry.getKey().immutable(), items, wanted);
					}
				}
			}
		}

		int blocks = radius * 16;

		for (Entity entity : level.getAllEntities()) {
			// Not getOffers(): it would create the trades.
			if (entity instanceof AbstractVillager && ((AbstractVillagerAccessor) entity).umbra$offers() instanceof MerchantOffers trades
					&& Math.abs(entity.getX() - center.getMiddleBlockX()) <= blocks && Math.abs(entity.getZ() - center.getMiddleBlockZ()) <= blocks) {
				addMatch(results, entity, trades, wanted);
			}
		}

		return results;
	}

	/** What the villager sells, and its price. */
	private static void addMatch(List<Found> results, Entity villager, List<MerchantOffer> trades, Query wanted) {
		for (MerchantOffer trade : trades) {
			if (wanted.matches(trade.getResult())) {
				ItemStack price = trade.getCostA();
				results.add(new Found(villager.blockPosition(), villager.getUUID(), trade.getResult().copyWithCount(1),
						price.getCount() + " " + price.getHoverName().getString()));
				return;
			}
		}
	}

	private static void addMatch(List<Found> results, BlockPos pos, List<ItemStack> items, Query wanted) {
		int count = 0;
		ItemStack icon = ItemStack.EMPTY;

		for (ItemStack stack : items) {
			if (wanted.matches(stack)) {
				count += stack.getCount();
				icon = icon.isEmpty() ? stack.copyWithCount(1) : icon;
			}

			// Shulker boxes stored in the chest.
			for (ItemStack inside : stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems()) {
				if (wanted.matches(inside)) {
					count += inside.getCount();
					icon = icon.isEmpty() ? inside.copyWithCount(1) : icon;
				}
			}
		}

		if (count > 0) {
			results.add(new Found(pos, null, icon, "x" + count));
		}
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (found.isEmpty() || client.level == null) {
			return;
		}

		int color = Palette.SEARCH.rgb();
		float partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		var forward = client.gameRenderer.getMainCamera().forwardVector();

		for (Found result : found) {
			if (result.villager() != null) {
				Entity villager = client.level.getEntity(result.villager());

				if (villager != null) {
					Vec3 center = EntityHighlights.addBox(villager, partialTick, camera, quads, lines, color).getCenter();
					addTracer(lines, forward, (float) center.x, (float) center.y, (float) center.z, color);
				}

				continue;
			}

			float x = (float) (result.pos().getX() - camera.x);
			float y = (float) (result.pos().getY() - camera.y);
			float z = (float) (result.pos().getZ() - camera.z);
			RegionMesh.addBox(quads, lines, x, y, z, 1, 1, 1, color, 0x90);
			addTracer(lines, forward, x + 0.5F, y + 0.5F, z + 0.5F, color);
		}
	}

	static void addTracer(RegionMesh.Vertices lines, Vector3fc forward, float x, float y, float z, int color) {
		lines.add(0, forward.x(), forward.y(), forward.z(), 0, 0, 0, color, 0x80);
		lines.add(0, x, y, z, 0, 0, 0, color, 0x80);
	}

	static void renderLabels(Minecraft client, GuiGraphics graphics) {
		for (Found result : found) {
			Entity villager = result.villager() == null ? null : client.level.getEntity(result.villager());

			if (villager != null) {
				EntityHighlights.drawAt(client, graphics, villager.position().add(0, villager.getBbHeight() + 0.5, 0), result.text(), Palette.SEARCH.rgb(), -9);
			} else if (result.villager() == null) {
				EntityHighlights.drawAt(client, graphics, Vec3.atCenterOf(result.pos()).add(0, 0.9, 0), result.text(), Palette.SEARCH.rgb(), -9);
			}
		}
	}
}
