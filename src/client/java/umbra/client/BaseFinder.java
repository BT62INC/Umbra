package umbra.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Looks for underground bases while travelling. The game keeps a list of the "block entities" of each chunk (chests, furnaces, beds...),
 * so nothing has to be scanned block by block. Neighbouring chunks are put together, and what they hold gives a score.
 */
final class BaseFinder {
	/** What players leave in a base. A strong clue is something the world almost never generates by itself. */
	enum Clue {
		STORAGE(2, false), SHULKER(8, true), ENDER_CHEST(8, true), ENCHANTING(8, true), BEACON(12, true), FURNACE(2, false), HOPPER(3, false),
		BED(3, false), BREWING(4, false), VILLAGER(4, false), REDSTONE(2, false), DECORATION(1, false);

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
				default -> null;
			};
		}

		Component describe(int count) {
			return Component.translatable("clue.umbra." + name().toLowerCase(Locale.ROOT), count);
		}
	}

	/** Places made by the world, recognised by blocks that are found nowhere else, or in this number in the chunk. */
	enum Structure {
		ANCIENT_CITY(1, false), TRIAL_CHAMBER(1, true), STRONGHOLD(1, false), FORTRESS(100, false), BASTION(4, false), END_CITY(50, true), DUNGEON(1, false);

		private final int minBlocks;
		/** Holds enough different things to be taken for a base. */
		private final boolean looksLikeBase;

		Structure(int minBlocks, boolean looksLikeBase) {
			this.minBlocks = minBlocks;
			this.looksLikeBase = looksLikeBase;
		}

		Component label() {
			return Component.translatable("structure.umbra." + name().toLowerCase(Locale.ROOT));
		}

		private static @Nullable Structure of(ResourceKey<Level> dimension, BlockState state) {
			Block block = state.getBlock();

			if (dimension == Level.NETHER) {
				return block == Blocks.NETHER_BRICKS ? FORTRESS : block == Blocks.GILDED_BLACKSTONE ? BASTION : null;
			} else if (dimension == Level.END) {
				return block == Blocks.PURPUR_BLOCK || block == Blocks.PURPUR_PILLAR ? END_CITY : null;
			}

			return block == Blocks.REINFORCED_DEEPSLATE ? ANCIENT_CITY : block == Blocks.END_PORTAL_FRAME ? STRONGHOLD : null;
		}
	}

	/** How easily something is called a base. */
	enum Sensitivity {
		LOW(24, 4), NORMAL(12, 3), HIGH(6, 2);

		private final int minScore;
		private final int minKinds;

		Sensitivity(int minScore, int minKinds) {
			this.minScore = minScore;
			this.minKinds = minKinds;
		}

		Sensitivity next() {
			return values()[(ordinal() + 1) % values().length];
		}

		Component label() {
			return Component.translatable("menu.umbra.sensitivity." + name().toLowerCase(Locale.ROOT));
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
			extend(pos);
		}

		void addAll(Findings other) {
			other.counts.forEach((clue, count) -> counts.merge(clue, count, Integer::sum));
			extend(other.minX, other.minY, other.minZ);
			extend(other.maxX, other.maxY, other.maxZ);
		}

		void extend(BlockPos pos) {
			extend(pos.getX(), pos.getY(), pos.getZ());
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
			return score(counts) >= sensitivity.minScore && (counts.size() >= sensitivity.minKinds || counts.keySet().stream().anyMatch(clue -> clue.strong));
		}

		private BaseStore.Base toBase(@Nullable Structure structure) {
			return new BaseStore.Base(level.dimension(), structure, new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ), counts);
		}
	}

	private record Group(LongOpenHashSet chunks, Findings findings) {
	}

	private static final int CHUNKS_PER_TICK = 60;
	/** Blocks of ground above, to leave out houses and villages. */
	private static final int MIN_DEPTH = 4;
	/** Found places farther than this are only in the list. Saved ones are shown at any distance. */
	private static final double SHOWN_DISTANCE = 512;
	private static final long BUDGET_NANOS = 1_500_000;
	/** Chunks this close belong to the same base. Two groups are then more than 32 blocks apart, so {@link BaseStore} does not take one for the other. */
	private static final int GROUP_CHUNKS = 2;

	private static final Long2ObjectOpenHashMap<Findings> CHUNKS = new Long2ObjectOpenHashMap<>();
	private static final ArrayDeque<LevelChunk> TO_READ = new ArrayDeque<>();
	/** Chunks already searched for structures: these do not change. */
	private static final LongOpenHashSet SEARCHED = new LongOpenHashSet();
	private static final EnumMap<Structure, Long2ObjectOpenHashMap<Findings>> STRUCTURES = new EnumMap<>(Structure.class);
	static Sensitivity sensitivity = Sensitivity.NORMAL;
	static boolean structures = true;
	private static @Nullable ClientPacketListener connection;
	private static @Nullable ClientLevel level;

	private BaseFinder() {
	}

	static int score(Map<Clue, Integer> counts) {
		return counts.entrySet().stream().mapToInt(entry -> entry.getKey().score * entry.getValue()).sum();
	}

	/** The three clues that count the most. */
	static String summary(BaseStore.Base base) {
		return base.clues.entrySet().stream().sorted(Comparator.comparingInt(entry -> -entry.getKey().score * entry.getValue())).limit(3)
				.map(entry -> entry.getKey().describe(entry.getValue()).getString()).collect(Collectors.joining(", "));
	}

	static void tick(Minecraft client) {
		if (connection != client.getConnection()) {
			connection = client.getConnection();

			if (connection == null) {
				BaseStore.save();
			} else {
				BaseStore.open(client);
			}
		}

		BaseStore.tick();

		if (level != client.level) {
			level = client.level;
			CHUNKS.clear();
			TO_READ.clear();
			SEARCHED.clear();
			STRUCTURES.clear();
		}

		if (level == null || client.player == null || !Feature.BASE_FINDER.enabled()) {
			return;
		}

		if (TO_READ.isEmpty()) {
			TO_READ.addAll(HighlightTracker.INSTANCE.loadedChunks());
		}

		long start = System.nanoTime();

		for (int i = 0; i < CHUNKS_PER_TICK && !TO_READ.isEmpty() && System.nanoTime() - start < BUDGET_NANOS; i++) {
			LevelChunk chunk = TO_READ.poll();
			read(chunk);

			if (SEARCHED.add(chunk.getPos().toLong())) {
				searchStructures(chunk);
			}
		}

		if (TO_READ.isEmpty()) {
			update(client);
		}
	}

	private static void searchStructures(LevelChunk chunk) {
		for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
			if (entry.getValue() instanceof TrialSpawnerBlockEntity || entry.getValue() instanceof VaultBlockEntity) {
				structureIn(chunk, Structure.TRIAL_CHAMBER).extend(entry.getKey());
			} else if (entry.getValue() instanceof SpawnerBlockEntity && isDungeon(entry.getKey())) {
				structureIn(chunk, Structure.DUNGEON).extend(entry.getKey());
			}
		}

		ResourceKey<Level> dimension = level.dimension();
		EnumMap<Structure, Integer> counts = new EnumMap<>(Structure.class);
		EnumMap<Structure, Findings> found = new EnumMap<>(Structure.class);

		for (int i = 0; i < chunk.getSectionsCount(); i++) {
			LevelChunkSection section = chunk.getSection(i);

			// Almost every section is ruled out by its short list of blocks.
			if (section.hasOnlyAir() || !section.maybeHas(state -> Structure.of(dimension, state) != null)) {
				continue;
			}

			int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));

			for (int index = 0; index < 4096; index++) {
				int x = index & 15;
				int y = index >> 8;
				int z = index >> 4 & 15;
				Structure structure = Structure.of(dimension, section.getBlockState(x, y, z));

				if (structure != null) {
					counts.merge(structure, 1, Integer::sum);
					found.computeIfAbsent(structure, key -> new Findings()).extend(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
				}
			}
		}

		found.forEach((structure, findings) -> {
			if (counts.get(structure) >= structure.minBlocks) {
				structureIn(chunk, structure).addAll(findings);
			}
		});
	}

	private static Findings structureIn(LevelChunk chunk, Structure structure) {
		return STRUCTURES.computeIfAbsent(structure, key -> new Long2ObjectOpenHashMap<>()).computeIfAbsent(chunk.getPos().toLong(), key -> new Findings());
	}

	/** The spawner of a dungeon stands on a floor of mossy cobblestone, unlike the ones of mineshafts and strongholds. */
	private static boolean isDungeon(BlockPos spawner) {
		int mossy = 0;

		for (BlockPos pos : BlockPos.betweenClosed(spawner.offset(-3, -1, -3), spawner.offset(3, -1, 3))) {
			if (level.getBlockState(pos).is(Blocks.MOSSY_COBBLESTONE)) {
				mossy++;
			}
		}

		return mossy >= 4;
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

	private static List<Group> groups(Long2ObjectOpenHashMap<Findings> chunks) {
		List<Group> groups = new ArrayList<>();
		LongOpenHashSet done = new LongOpenHashSet();

		for (long start : chunks.keySet().toLongArray()) {
			if (!done.add(start)) {
				continue;
			}

			Group group = new Group(new LongOpenHashSet(), new Findings());
			LongArrayFIFOQueue next = new LongArrayFIFOQueue();
			next.enqueue(start);

			while (!next.isEmpty()) {
				long key = next.dequeueLong();
				group.chunks.add(key);
				group.findings.addAll(chunks.get(key));

				for (int dx = -GROUP_CHUNKS; dx <= GROUP_CHUNKS; dx++) {
					for (int dz = -GROUP_CHUNKS; dz <= GROUP_CHUNKS; dz++) {
						long neighbour = ChunkPos.asLong(ChunkPos.getX(key) + dx, ChunkPos.getZ(key) + dz);

						if (chunks.containsKey(neighbour) && done.add(neighbour)) {
							next.enqueue(neighbour);
						}
					}
				}
			}

			groups.add(group);
		}

		return groups;
	}

	/** Is this group what the world put there, and nothing more? A player may well live in such a place. */
	private static boolean isOnlyStructure(Group group) {
		for (Map.Entry<Structure, Long2ObjectOpenHashMap<Findings>> entry : STRUCTURES.entrySet()) {
			Structure structure = entry.getKey();

			if (!structure.looksLikeBase || group.findings.counts.keySet().stream()
					.anyMatch(clue -> clue.strong && !(structure == Structure.END_CITY && clue == Clue.ENDER_CHEST))) {
				continue;
			}

			for (long key : group.chunks) {
				for (int dx = -GROUP_CHUNKS; dx <= GROUP_CHUNKS; dx++) {
					for (int dz = -GROUP_CHUNKS; dz <= GROUP_CHUNKS; dz++) {
						if (entry.getValue().containsKey(ChunkPos.asLong(ChunkPos.getX(key) + dx, ChunkPos.getZ(key) + dz))) {
							return true;
						}
					}
				}
			}
		}

		return false;
	}

	private static void update(Minecraft client) {
		if (structures) {
			STRUCTURES.forEach((structure, chunks) -> groups(chunks).forEach(group -> publish(client, group.findings.toBase(structure))));
		}

		for (Group group : groups(withVillagers())) {
			if (group.findings.isBase()) {
				BaseStore.Base base = group.findings.toBase(null);

				if (isOnlyStructure(group)) {
					BaseStore.retract(base);
				} else {
					publish(client, base);
				}
			}
		}
	}

	private static void publish(Minecraft client, BaseStore.Base base) {
		if (BaseStore.add(base)) {
			long distance = Math.round(distance(client, base));
			boolean isBase = base.structure == null;
			client.getToastManager().addToast(new UmbraToast(base, isBase ? Component.translatable("toast.umbra.base", distance)
					: Component.translatable("toast.umbra.structure", distance), isBase ? 0xFFFFFF55 : 0xFF80C0FF,
					isBase ? Component.literal(summary(base)) : base.structure.label(), new ItemStack(isBase ? Items.ENDER_CHEST : Items.FILLED_MAP), 6000));
			client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, isBase ? 1.4F : 1.0F));
		}
	}

	static double distance(Minecraft client, BaseStore.Base base) {
		return base.center().distanceTo(client.player.position());
	}

	private static boolean isShown(Minecraft client, BaseStore.Base base) {
		if (client.level == null || client.player == null || base.dimension != client.level.dimension()) {
			return false;
		}

		return switch (base.status) {
			case SAVED -> base.shown;
			case FOUND -> Feature.BASE_FINDER.enabled() && (structures || base.structure == null) && distance(client, base) < SHOWN_DISTANCE;
			case DELETED -> false;
		};
	}

	private static int color(BaseStore.Base base) {
		return (base.status == BaseStore.Status.SAVED ? Palette.SAVED_BASES : Palette.BASES).rgb();
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		for (BaseStore.Base base : BaseStore.all()) {
			if (isShown(client, base)) {
				int color = color(base);
				BlockPos size = base.max.subtract(base.min);
				RegionMesh.addBox(quads, lines, (float) (base.min.getX() - camera.x), (float) (base.min.getY() - camera.y), (float) (base.min.getZ() - camera.z),
						size.getX() + 1, size.getY() + 1, size.getZ() + 1, color, 0x30);
				// Up to the sky, to find it again from the air.
				Vec3 center = base.center().subtract(camera);
				lines.add(0, (float) center.x, (float) center.y, (float) center.z, 0, 0, 0, color, 0xFF);
				lines.add(0, (float) center.x, (float) (client.level.getMaxY() - camera.y), (float) center.z, 0, 0, 0, color, 0xFF);
			}
		}
	}

	static void renderLabels(Minecraft client, GuiGraphics graphics) {
		for (BaseStore.Base base : BaseStore.all()) {
			if (isShown(client, base)) {
				EntityHighlights.drawAt(client, graphics, base.center(), base.title() + " " + Math.round(distance(client, base)) + " m", color(base), -10);

				if (base.status == BaseStore.Status.FOUND && base.structure == null) {
					EntityHighlights.drawAt(client, graphics, base.center(), summary(base), 0xFFFFFF, 1);
				}
			}
		}
	}
}
