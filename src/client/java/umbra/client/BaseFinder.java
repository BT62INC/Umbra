package umbra.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.ShelfBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Looks for underground bases while travelling. The game keeps a list of the "block entities" of each chunk (chests, furnaces, beds...),
 * so nothing has to be scanned block by block. Neighbouring chunks are put together, and what they hold gives a score.
 */
final class BaseFinder {
	/** What players leave in a base. A strong clue is something the world almost never generates by itself. */
	private enum Clue {
		STORAGE(2, false), SHULKER(8, true), ENDER_CHEST(8, true), ENCHANTING(8, true), BEACON(12, true), FURNACE(2, false), HOPPER(3, false),
		BED(3, false), BREWING(4, false), VILLAGER(4, false), REDSTONE(2, false), DECORATION(1, false),
		/** Trial chambers are full of chests and hoppers, but are not bases. */
		TRIAL_CHAMBER(-20, false);

		static final Clue[] VALUES = values();
		final int score;
		final boolean strong;

		Clue(int score, boolean strong) {
			this.score = score;
			this.strong = strong;
		}

		static @Nullable Clue of(BlockEntity entity) {
			return switch (entity) {
				case ChestBlockEntity chest -> STORAGE;
				case BarrelBlockEntity barrel -> STORAGE;
				case ShulkerBoxBlockEntity shulker -> SHULKER;
				case EnderChestBlockEntity chest -> ENDER_CHEST;
				case EnchantingTableBlockEntity table -> ENCHANTING;
				case BeaconBlockEntity beacon -> BEACON;
				case ConduitBlockEntity conduit -> BEACON;
				case AbstractFurnaceBlockEntity furnace -> FURNACE;
				case HopperBlockEntity hopper -> HOPPER;
				case BedBlockEntity bed -> BED;
				case BrewingStandBlockEntity stand -> BREWING;
				case DispenserBlockEntity dispenser -> REDSTONE;
				case CrafterBlockEntity crafter -> REDSTONE;
				case ComparatorBlockEntity comparator -> REDSTONE;
				case SignBlockEntity sign -> DECORATION;
				case BannerBlockEntity banner -> DECORATION;
				case LecternBlockEntity lectern -> DECORATION;
				case JukeboxBlockEntity jukebox -> DECORATION;
				case ShelfBlockEntity shelf -> DECORATION;
				case TrialSpawnerBlockEntity spawner -> TRIAL_CHAMBER;
				case VaultBlockEntity vault -> TRIAL_CHAMBER;
				default -> null;
			};
		}

		Component describe(int count) {
			return Component.translatable("clue.umbra." + name().toLowerCase(Locale.ROOT), count);
		}
	}

	/** Clues of a chunk, or of several put together. */
	private static final class Findings {
		private final EnumMap<Clue, Integer> counts = new EnumMap<>(Clue.class);
		private int minX = Integer.MAX_VALUE;
		private int minY = Integer.MAX_VALUE;
		private int minZ = Integer.MAX_VALUE;
		private int maxX = Integer.MIN_VALUE;
		private int maxY = Integer.MIN_VALUE;
		private int maxZ = Integer.MIN_VALUE;

		void add(Clue clue, BlockPos pos) {
			counts.merge(clue, 1, Integer::sum);
			extend(pos.getX(), pos.getY(), pos.getZ());
		}

		void addAll(Findings other) {
			other.counts.forEach((clue, count) -> counts.merge(clue, count, Integer::sum));
			extend(other.minX, other.minY, other.minZ);
			extend(other.maxX, other.maxY, other.maxZ);
		}

		private void extend(int x, int y, int z) {
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			minZ = Math.min(minZ, z);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, y);
			maxZ = Math.max(maxZ, z);
		}

		private boolean isBase() {
			int score = counts.entrySet().stream().mapToInt(entry -> entry.getKey().score * entry.getValue()).sum();
			return score >= MIN_SCORE && (counts.size() >= MIN_KINDS || counts.keySet().stream().anyMatch(clue -> clue.strong));
		}

		/** The three clues that count the most. */
		private Component summary() {
			MutableComponent text = Component.empty();
			List<Map.Entry<Clue, Integer>> best = counts.entrySet().stream().filter(entry -> entry.getKey().score > 0)
					.sorted(Comparator.comparingInt(entry -> -entry.getKey().score * entry.getValue())).limit(3).toList();

			for (int i = 0; i < best.size(); i++) {
				text.append(i == 0 ? "" : ", ").append(best.get(i).getKey().describe(best.get(i).getValue()));
			}

			return text;
		}
	}

	record Base(ResourceKey<Level> dimension, BlockPos min, BlockPos max, Component summary) {
		Vec3 center() {
			return new Vec3((min.getX() + max.getX() + 1) / 2.0, (min.getY() + max.getY() + 1) / 2.0, (min.getZ() + max.getZ() + 1) / 2.0);
		}

		private boolean isNear(Base other) {
			return dimension == other.dimension && min.getX() - SAME_BASE_DISTANCE <= other.max.getX() && max.getX() + SAME_BASE_DISTANCE >= other.min.getX()
					&& min.getZ() - SAME_BASE_DISTANCE <= other.max.getZ() && max.getZ() + SAME_BASE_DISTANCE >= other.min.getZ();
		}
	}

	private static final int CHUNKS_PER_TICK = 60;
	/** Blocks of ground above, to leave out houses and villages. */
	private static final int MIN_DEPTH = 4;
	private static final int MIN_SCORE = 12;
	private static final int MIN_KINDS = 3;
	/** Chunks this close belong to the same base. Two groups are then more than 32 blocks apart, so they are never taken for the same one below. */
	private static final int GROUP_CHUNKS = 2;
	private static final int SAME_BASE_DISTANCE = 24;

	private static final Long2ObjectOpenHashMap<Findings> CHUNKS = new Long2ObjectOpenHashMap<>();
	private static final ArrayDeque<LevelChunk> TO_READ = new ArrayDeque<>();
	private static final List<Base> BASES = new ArrayList<>();
	private static @Nullable ClientPacketListener connection;
	private static @Nullable ClientLevel level;

	private BaseFinder() {
	}

	/** Found since the player joined, in every dimension. */
	static List<Base> bases() {
		return BASES;
	}

	static void forget() {
		BASES.clear();
		CHUNKS.clear();
		TO_READ.clear();
	}

	static void tick(Minecraft client) {
		if (connection != client.getConnection()) {
			connection = client.getConnection();
			forget();
		}

		if (level != client.level) {
			level = client.level;
			CHUNKS.clear();
			TO_READ.clear();
		}

		if (level == null || client.player == null || !Feature.BASE_FINDER.enabled()) {
			return;
		}

		if (TO_READ.isEmpty()) {
			TO_READ.addAll(HighlightTracker.INSTANCE.loadedChunks());
		}

		for (int i = 0; i < CHUNKS_PER_TICK && !TO_READ.isEmpty(); i++) {
			read(TO_READ.poll());
		}

		if (TO_READ.isEmpty()) {
			update(client);
		}
	}

	private static boolean isUnderground(LevelChunk chunk, BlockPos pos) {
		return pos.getY() <= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX() & 15, pos.getZ() & 15) - MIN_DEPTH;
	}

	private static void read(LevelChunk chunk) {
		Findings findings = new Findings();

		for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
			Clue clue = Clue.of(entry.getValue());

			if (clue != null && isUnderground(chunk, entry.getKey())) {
				findings.add(clue, entry.getKey());
			}
		}

		if (findings.counts.isEmpty()) {
			CHUNKS.remove(chunk.getPos().toLong());
		} else {
			CHUNKS.put(chunk.getPos().toLong(), findings);
		}
	}

	/** Villagers move, so they are counted apart, each time. */
	private static Long2ObjectOpenHashMap<Findings> withVillagers() {
		Long2ObjectOpenHashMap<Findings> result = new Long2ObjectOpenHashMap<>(CHUNKS);
		LongOpenHashSet copied = new LongOpenHashSet();

		for (Entity entity : level.entitiesForRendering()) {
			if (entity instanceof Villager) {
				LevelChunk chunk = level.getChunk(entity.chunkPosition().x, entity.chunkPosition().z);

				if (isUnderground(chunk, entity.blockPosition())) {
					long key = entity.chunkPosition().toLong();

					if (copied.add(key)) {
						Findings copy = new Findings();

						if (result.containsKey(key)) {
							copy.addAll(result.get(key));
						}

						result.put(key, copy);
					}

					result.get(key).add(Clue.VILLAGER, entity.blockPosition());
				}
			}
		}

		return result;
	}

	private static void update(Minecraft client) {
		Long2ObjectOpenHashMap<Findings> chunks = withVillagers();
		LongOpenHashSet done = new LongOpenHashSet();

		for (long start : chunks.keySet().toLongArray()) {
			if (!done.add(start)) {
				continue;
			}

			Findings group = new Findings();
			ArrayDeque<Long> next = new ArrayDeque<>();
			next.add(start);

			while (!next.isEmpty()) {
				long key = next.poll();
				group.addAll(chunks.get(key));

				for (int dx = -GROUP_CHUNKS; dx <= GROUP_CHUNKS; dx++) {
					for (int dz = -GROUP_CHUNKS; dz <= GROUP_CHUNKS; dz++) {
						long neighbour = ChunkPos.asLong(ChunkPos.getX(key) + dx, ChunkPos.getZ(key) + dz);

						if (chunks.containsKey(neighbour) && done.add(neighbour)) {
							next.add(neighbour);
						}
					}
				}
			}

			if (group.isBase()) {
				publish(client, new Base(level.dimension(), new BlockPos(group.minX, group.minY, group.minZ),
						new BlockPos(group.maxX, group.maxY, group.maxZ), group.summary()));
			}
		}
	}

	private static void publish(Minecraft client, Base base) {
		for (int i = 0; i < BASES.size(); i++) {
			// The same base, seen better or changed since: it keeps its place in the list.
			if (BASES.get(i).isNear(base)) {
				BASES.set(i, base);
				BASES.subList(i + 1, BASES.size()).removeIf(base::isNear);
				return;
			}
		}

		BASES.add(base);
		client.getToastManager().addToast(new UmbraToast(base, Component.translatable("toast.umbra.base", Math.round(distance(client, base))), 0xFFFFFF55,
				base.summary(), new ItemStack(Items.ENDER_CHEST), 6000));
		client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.4F));
	}

	static double distance(Minecraft client, Base base) {
		return base.center().distanceTo(client.player.position());
	}

	private static boolean isShown(Minecraft client, Base base) {
		return client.level != null && Feature.BASE_FINDER.enabled() && base.dimension() == client.level.dimension();
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		for (Base base : BASES) {
			if (isShown(client, base)) {
				int color = Palette.BASES.rgb();
				BlockPos size = base.max().subtract(base.min());
				RegionMesh.addBox(quads, lines, (float) (base.min().getX() - camera.x), (float) (base.min().getY() - camera.y), (float) (base.min().getZ() - camera.z),
						size.getX() + 1, size.getY() + 1, size.getZ() + 1, color, 0x30);
				// Up to the sky, to find it again from the air.
				Vec3 center = base.center().subtract(camera);
				lines.add(0, (float) center.x, (float) center.y, (float) center.z, 0, 0, 0, color, 0xFF);
				lines.add(0, (float) center.x, (float) (client.level.getMaxY() - camera.y), (float) center.z, 0, 0, 0, color, 0xFF);
			}
		}
	}

	static void renderLabels(Minecraft client, GuiGraphics graphics) {
		for (Base base : BASES) {
			if (isShown(client, base)) {
				String title = Component.translatable("menu.umbra.bases.label", Math.round(distance(client, base))).getString();
				EntityHighlights.drawAt(client, graphics, base.center(), title, Palette.BASES.rgb(), -10);
				EntityHighlights.drawAt(client, graphics, base.center(), base.summary().getString(), 0xFFFFFF, 1);
			}
		}
	}
}
