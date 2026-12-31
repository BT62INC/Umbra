package umbra.client;

import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Single background thread that owns the scan results and turns them into meshes.
 * Tasks run in the order they were submitted, so a late scan can never bring back an unloaded chunk.
 */
final class HighlightWorker {
	private static final Logger LOGGER = LoggerFactory.getLogger("umbra");
	/** Changes are gathered for this long before meshes are rebuilt, unless there is nothing else to do. */
	private static final long REBUILD_INTERVAL_NANOS = TimeUnit.MILLISECONDS.toNanos(400);

	/** Out of the 4096 blocks of a section. */
	private static final int MAX_SEARCHED = 1024;

	record SectionCopy(int sectionY, LevelChunkSection blocks) {
	}

	/**
	 * Contents of one 16x16x16 section. Bit index: {@code x | z << 4 | y << 8}.
	 *
	 * @param sculk sculk cells, or null when there are none
	 * @param caves cave air cells, or null when there are none
	 * @param searched blocks chosen by the player, or null when there are none
	 * @param boxes single blocks to show, as {@code index | BlockKind << 12}
	 */
	record SectionData(long @Nullable [] sculk, long @Nullable [] caves, long @Nullable [] searched, int[] boxes) {
	}

	/** Blocks shown one by one. */
	enum BlockKind {
		SHRIEKER(Palette.SHRIEKERS, 0.5F, RegionMesh.Layer.SCULK_BLOCKS),
		CATALYST(Palette.CATALYSTS, 1.0F, RegionMesh.Layer.SCULK_BLOCKS),
		CHEST(Palette.CHESTS, 1.0F, RegionMesh.Layer.CHESTS),
		ENDER_CHEST(Palette.ENDER_CHESTS, 1.0F, RegionMesh.Layer.CHESTS),
		BARREL(Palette.BARRELS, 1.0F, RegionMesh.Layer.BARRELS),
		SPAWNER(Palette.SPAWNERS, 1.0F, RegionMesh.Layer.SPAWNERS),
		NETHER_PORTAL(Palette.NETHER_PORTALS, 1.0F, RegionMesh.Layer.PORTALS),
		END_PORTAL(Palette.END_PORTALS, 0.8F, RegionMesh.Layer.PORTALS),
		CROP(Palette.CROPS, 0.9F, RegionMesh.Layer.CROPS);

		static final BlockKind[] VALUES = values();
		final Palette color;
		final float height;
		final RegionMesh.Layer layer;

		BlockKind(Palette color, float height, RegionMesh.Layer layer) {
			this.color = color;
			this.height = height;
			this.layer = layer;
		}

		static @Nullable BlockKind of(Block block) {
			if (block == Blocks.SCULK_SHRIEKER) {
				return SHRIEKER;
			} else if (block == Blocks.SCULK_CATALYST) {
				return CATALYST;
			} else if (block == Blocks.ENDER_CHEST) {
				return ENDER_CHEST;
			} else if (block == Blocks.BARREL) {
				return BARREL;
			} else if (block == Blocks.SPAWNER || block == Blocks.TRIAL_SPAWNER) {
				return SPAWNER;
			} else if (block == Blocks.NETHER_PORTAL) {
				return NETHER_PORTAL;
			} else if (block == Blocks.END_PORTAL || block == Blocks.END_PORTAL_FRAME || block == Blocks.END_GATEWAY) {
				return END_PORTAL;
			}

			return HighlightTracker.isContainer(block) ? CHEST : null;
		}
	}

	private final LinkedBlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
	private final AtomicInteger outstanding = new AtomicInteger();
	private volatile boolean meshesPending;

	// Only touched by the worker thread.
	private final Long2ObjectOpenHashMap<SectionData> sections = new Long2ObjectOpenHashMap<>();
	/** Section Y values holding data, per chunk column. */
	private final Long2ObjectOpenHashMap<LongOpenHashSet> sectionsByChunk = new Long2ObjectOpenHashMap<>();
	private final LongOpenHashSet dirtyRegions = new LongOpenHashSet();
	private int epoch;

	// Render thread copy of the epoch.
	private int submittedEpoch;

	HighlightWorker() {
		Thread thread = new Thread(this::run, "Umbra scanner");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		thread.start();
	}

	void reset() {
		int newEpoch = ++submittedEpoch;
		HighlightRenderer.setEpoch(newEpoch);
		submit(() -> {
			epoch = newEpoch;
			sections.clear();
			sectionsByChunk.clear();
			dirtyRegions.clear();
		});
	}

	void scanChunk(int chunkX, int chunkZ, List<SectionCopy> copies, int @Nullable [] ceiling) {
		submit(() -> {
			clearChunk(chunkX, chunkZ);

			for (SectionCopy copy : copies) {
				put(SectionPos.asLong(chunkX, copy.sectionY(), chunkZ), read(copy.blocks(), copy.sectionY(), ceiling));
			}
		});
	}

	void scanSection(long key, @Nullable LevelChunkSection copy, int @Nullable [] ceiling) {
		submit(() -> put(key, copy == null ? null : read(copy, SectionPos.y(key), ceiling)));
	}

	void removeChunk(int chunkX, int chunkZ) {
		submit(() -> clearChunk(chunkX, chunkZ));
	}

	boolean isIdle() {
		return outstanding.get() == 0 && !meshesPending;
	}

	private void submit(Runnable task) {
		outstanding.incrementAndGet();
		tasks.add(task);
	}

	private void run() {
		long lastRebuild = System.nanoTime();

		while (true) {
			try {
				Runnable task = dirtyRegions.isEmpty() ? tasks.take() : tasks.poll(20, TimeUnit.MILLISECONDS);

				if (task != null) {
					try {
						task.run();
					} finally {
						meshesPending = !dirtyRegions.isEmpty();
						outstanding.decrementAndGet();
					}
				}

				if (!dirtyRegions.isEmpty() && (task == null || System.nanoTime() - lastRebuild > REBUILD_INTERVAL_NANOS)) {
					rebuildDirtyRegions();
					lastRebuild = System.nanoTime();
				}
			} catch (InterruptedException e) {
				return;
			} catch (RuntimeException e) {
				LOGGER.error("Block scan failed", e);
			}
		}
	}

	private void rebuildDirtyRegions() {
		long[] regions = dirtyRegions.toLongArray();
		dirtyRegions.clear();

		for (long region : regions) {
			HighlightRenderer.submit(RegionMesh.build(epoch, region, sections));
		}

		meshesPending = false;
	}

	private void clearChunk(int chunkX, int chunkZ) {
		LongOpenHashSet keys = sectionsByChunk.remove(SectionPos.asLong(chunkX, 0, chunkZ));

		if (keys != null) {
			for (long key : keys) {
				sections.remove(key);
				markDirty(key);
			}
		}
	}

	private void put(long key, @Nullable SectionData data) {
		long column = SectionPos.asLong(SectionPos.x(key), 0, SectionPos.z(key));
		SectionData previous = data == null ? sections.remove(key) : sections.put(key, data);

		if (data != null) {
			sectionsByChunk.computeIfAbsent(column, k -> new LongOpenHashSet()).add(key);
		} else if (previous != null) {
			LongOpenHashSet keys = sectionsByChunk.get(column);
			keys.remove(key);

			if (keys.isEmpty()) {
				sectionsByChunk.remove(column);
			}
		}

		if (data != null || previous != null) {
			markDirty(key);
		}
	}

	/** Faces and edges depend on the neighbouring sections, so regions next to the section are rebuilt as well. */
	private void markDirty(long key) {
		int x = SectionPos.x(key);
		int z = SectionPos.z(key);

		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				dirtyRegions.add(RegionMesh.regionOfChunk(x + dx, z + dz));
			}
		}
	}

	private static @Nullable SectionData read(LevelChunkSection blocks, int sectionY, int @Nullable [] ceiling) {
		long[] sculk = null;
		long[] caves = null;
		long[] searched = null;
		int searchedCount = 0;
		Set<Block> wanted = Filters.searchedBlocks();
		IntArrayList boxes = new IntArrayList();
		int baseY = SectionPos.sectionToBlockCoord(sectionY);

		for (int index = 0; index < 4096; index++) {
			BlockState state = blocks.getBlockState(index & 15, index >> 8, index >> 4 & 15);

			if (state.isAir()) {
				if (ceiling != null && baseY + (index >> 8) < ceiling[index & 255]) {
					caves = caves == null ? new long[64] : caves;
					caves[index >> 6] |= 1L << index;
				}

				continue;
			}

			if (HighlightTracker.isZoneBlock(state)) {
				sculk = sculk == null ? new long[64] : sculk;
				sculk[index >> 6] |= 1L << index;
			}

			BlockKind kind = BlockKind.of(state.getBlock());

			if (wanted.contains(state.getBlock())) {
				searched = searched == null ? new long[64] : searched;
				searched[index >> 6] |= 1L << index;
				searchedCount++;
			}

			if (kind == null && Crops.isRipe(state)) {
				kind = BlockKind.CROP;
			}

			if (kind != null) {
				boxes.add(index | kind.ordinal() << 12);
			}
		}

		// The rock itself, such as stone: showing it would only fill the screen.
		if (searchedCount > MAX_SEARCHED) {
			searched = null;
		}

		return sculk == null && caves == null && searched == null && boxes.isEmpty() ? null : new SectionData(sculk, caves, searched, boxes.toIntArray());
	}
}
