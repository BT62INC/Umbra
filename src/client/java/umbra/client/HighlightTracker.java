package umbra.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Render-thread side: knows which chunks the client holds and feeds them to {@link HighlightWorker}.
 *
 * <p>A chunk section is first tested through its block palette, which is nearly free and rejects almost everything.
 * Only sections that can contain something to show are copied and read block by block, on the worker thread.
 * Nothing is scanned while every block highlight is off.
 */
public final class HighlightTracker {
	public static final HighlightTracker INSTANCE = new HighlightTracker();

	/** Time allowed per tick (50 ms) for palette tests and copies. */
	private static final long SCAN_BUDGET_NANOS = 1_500_000L;
	/** A cave is air at least this far below the surface, which leaves out most houses and overhangs. */
	private static final int CAVE_DEPTH = 5;

	private final Long2ObjectOpenHashMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
	private final ArrayDeque<LevelChunk> pendingChunks = new ArrayDeque<>();
	private final LongOpenHashSet pendingChunkKeys = new LongOpenHashSet();
	private final LongOpenHashSet changedSections = new LongOpenHashSet();
	/** Chunks whose last scan included caves. */
	private final LongOpenHashSet caveChunks = new LongOpenHashSet();
	private final HighlightWorker worker = new HighlightWorker();

	private @Nullable ClientLevel level;
	private ChunkPos center = ChunkPos.ZERO;
	private boolean sculk;
	private boolean chests;
	private boolean barrels;
	private boolean caves;
	private boolean spawners;
	private boolean portals;
	private boolean crops;
	private boolean blockSearch;
	private int ticks;
	private long maxTickNanos;

	private HighlightTracker() {
	}

	/** Blocks that make up a "warden cave". Veins are left out: they are only a thin fringe around sculk. */
	static boolean isZoneBlock(BlockState state) {
		Block block = state.getBlock();
		return block == Blocks.SCULK || block == Blocks.SCULK_SENSOR || block == Blocks.SCULK_SHRIEKER || block == Blocks.SCULK_CATALYST;
	}

	static boolean isContainer(Block block) {
		return block instanceof AbstractChestBlock || block == Blocks.BARREL;
	}

	/** Is this block shown by one of the enabled highlights, caves aside? */
	private boolean isRelevant(BlockState state) {
		return sculk && isZoneBlock(state) || chests && state.getBlock() instanceof AbstractChestBlock || barrels && state.getBlock() == Blocks.BARREL
				|| (spawners || portals) && isSpawnerOrPortal(state.getBlock()) || crops && Crops.isRipe(state)
				|| blockSearch && Filters.searchedBlocks().contains(state.getBlock());
	}

	private boolean isSpawnerOrPortal(Block block) {
		HighlightWorker.BlockKind kind = HighlightWorker.BlockKind.of(block);
		return kind != null && (spawners && kind.layer == RegionMesh.Layer.SPAWNERS || portals && kind.layer == RegionMesh.Layer.PORTALS);
	}

	private boolean active() {
		return sculk || chests || barrels || caves || spawners || portals || crops || blockSearch;
	}

	Collection<LevelChunk> loadedChunks() {
		return chunks.values();
	}

	/** Everything is read again; what is already on screen stays until its replacement is ready. */
	void onLayersChanged() {
		sculk = Feature.SCULK.enabled() || Feature.SCULK_BLOCKS.enabled();
		chests = Feature.CHESTS.enabled();
		barrels = Feature.BARRELS.enabled();
		caves = Feature.CAVES.enabled();
		spawners = Feature.SPAWNERS.enabled();
		portals = Feature.PORTALS.enabled();
		crops = Feature.CROPS.enabled();
		blockSearch = Feature.BLOCK_SEARCH.enabled() && !Filters.searchedBlocks().isEmpty();

		if (!active()) {
			clearScan();
			return;
		}

		pendingChunks.clear();
		pendingChunkKeys.clear();
		List<LevelChunk> all = new ArrayList<>(chunks.values());
		all.sort(Comparator.comparingInt(chunk -> chunk.getPos().distanceSquared(center)));
		all.forEach(this::enqueue);
	}

	/** Caves are everywhere, so only those around the player are kept: follow the player's moves. */
	private void updateCaveArea() {
		for (LevelChunk chunk : chunks.values()) {
			int distance = chunk.getPos().getChessboardDistance(center);
			boolean scanned = caveChunks.contains(chunk.getPos().toLong());

			if (scanned ? distance > Distance.CAVES.value() + 2 : distance <= Distance.CAVES.value()) {
				enqueue(chunk);
			}
		}
	}

	/** Forgets every scan result, but not which chunks are loaded. */
	private void clearScan() {
		pendingChunks.clear();
		pendingChunkKeys.clear();
		changedSections.clear();
		caveChunks.clear();
		HighlightRenderer.clear();
		worker.reset();
	}

	private void switchLevel(@Nullable ClientLevel newLevel) {
		if (level != newLevel) {
			level = newLevel;
			chunks.clear();
			clearScan();
		}
	}

	private void enqueue(LevelChunk chunk) {
		if (pendingChunkKeys.add(chunk.getPos().toLong())) {
			pendingChunks.add(chunk);
		}
	}

	void onChunkLoad(ClientLevel world, LevelChunk chunk) {
		switchLevel(world);
		chunks.put(chunk.getPos().toLong(), chunk);

		if (active()) {
			enqueue(chunk);
		}
	}

	void onChunkUnload(ClientLevel world, LevelChunk chunk) {
		long key = chunk.getPos().toLong();

		if (world == level && chunks.remove(key, chunk) && active()) {
			caveChunks.remove(key);
			worker.removeChunk(chunk.getPos().x, chunk.getPos().z);
		}
	}

	public void onBlockChanged(ClientLevel world, BlockPos pos, BlockState oldState, BlockState newState) {
		if (active() && world == level && (oldState.getBlock() != newState.getBlock() && (isRelevant(oldState) || isRelevant(newState)
				|| caves && oldState.isAir() != newState.isAir()) || crops && Crops.isRipe(oldState) != Crops.isRipe(newState))) {
			changedSections.add(SectionPos.asLong(pos));
		}
	}

	void tick(@Nullable ClientLevel currentLevel) {
		switchLevel(currentLevel);

		LocalPlayer player = Minecraft.getInstance().player;

		if (player != null && !player.chunkPosition().equals(center)) {
			center = player.chunkPosition();

			if (caves) {
				updateCaveArea();
			}
		}

		if (level != null && ++ticks % 20 == 0) {
			forgetLostChunks();
		}

		if (!active() || level == null) {
			return;
		}

		long start = System.nanoTime();

		// Block changes first, so that they show up at once.
		for (long key : changedSections) {
			LevelChunk chunk = chunks.get(ChunkPos.asLong(SectionPos.x(key), SectionPos.z(key)));

			// A chunk still waiting for its first scan will be read whole anyway.
			if (chunk != null && !pendingChunkKeys.contains(chunk.getPos().toLong())) {
				int[] ceiling = caveChunks.contains(chunk.getPos().toLong()) ? caveCeiling(chunk) : null;
				worker.scanSection(key, copyIfRelevant(chunk, chunk.getSectionIndexFromSectionY(SectionPos.y(key)), ceiling), ceiling);
			}
		}

		changedSections.clear();

		while (!pendingChunks.isEmpty() && System.nanoTime() - start < SCAN_BUDGET_NANOS) {
			LevelChunk chunk = pendingChunks.poll();
			long key = chunk.getPos().toLong();
			pendingChunkKeys.remove(key);
			LevelChunk current = chunks.get(key);

			if (current != null) {
				scanChunk(current);
			}
		}

		maxTickNanos = Math.max(maxTickNanos, System.nanoTime() - start);
	}

	/** After a long teleport the game leaves old chunks behind without any unload event. */
	private void forgetLostChunks() {
		chunks.values().removeIf(chunk -> {
			ChunkPos pos = chunk.getPos();

			if (level.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false) == chunk) {
				return false;
			}

			if (active()) {
				caveChunks.remove(pos.toLong());
				worker.removeChunk(pos.x, pos.z);
			}

			return true;
		});
	}

	private void scanChunk(LevelChunk chunk) {
		boolean withCaves = caves && !chunk.getLevel().dimensionType().hasCeiling() && chunk.getPos().getChessboardDistance(center) <= Distance.CAVES.value();
		int[] ceiling = withCaves ? caveCeiling(chunk) : null;
		List<HighlightWorker.SectionCopy> copies = new ArrayList<>();

		if (withCaves) {
			caveChunks.add(chunk.getPos().toLong());
		} else {
			caveChunks.remove(chunk.getPos().toLong());
		}

		for (int i = 0; i < chunk.getSectionsCount(); i++) {
			LevelChunkSection copy = copyIfRelevant(chunk, i, ceiling);

			if (copy != null) {
				copies.add(new HighlightWorker.SectionCopy(chunk.getSectionYFromSectionIndex(i), copy));
			}
		}

		worker.scanChunk(chunk.getPos().x, chunk.getPos().z, copies, ceiling);
	}

	/** For each column (x | z << 4), the height below which air counts as a cave. The last value is the highest one. */
	private static int[] caveCeiling(LevelChunk chunk) {
		int[] ceiling = new int[257];
		ceiling[256] = Integer.MIN_VALUE;

		for (int i = 0; i < 256; i++) {
			ceiling[i] = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i & 15, i >> 4) - CAVE_DEPTH;
			ceiling[256] = Math.max(ceiling[256], ceiling[i]);
		}

		return ceiling;
	}

	private @Nullable LevelChunkSection copyIfRelevant(LevelChunk chunk, int sectionIndex, int @Nullable [] ceiling) {
		LevelChunkSection section = chunk.getSection(sectionIndex);
		boolean underground = ceiling != null && SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(sectionIndex)) < ceiling[256];

		if (section.hasOnlyAir()) {
			return underground ? section.copy() : null;
		}

		return section.maybeHas(state -> isRelevant(state) || underground && state.isAir()) ? section.copy() : null;
	}

	/** True once everything received so far has been scanned and handed to the renderer. */
	public boolean isIdle() {
		return pendingChunks.isEmpty() && changedSections.isEmpty() && worker.isIdle();
	}

	/** Longest time spent in one tick since the last call, for the automated test. */
	public long takeMaxTickNanos() {
		long result = maxTickNanos;
		maxTickNanos = 0;
		return result;
	}
}
