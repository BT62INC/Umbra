package umbra.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Function;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.jspecify.annotations.Nullable;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

import umbra.client.HighlightWorker.BlockKind;
import umbra.client.HighlightWorker.SectionData;

/**
 * Ready-to-upload vertices (position + colour) for a column of 4x4 chunks, relative to the region's corner at Y 0.
 *
 * <p>Neighbouring sculk blocks are merged: hidden faces are dropped, visible ones are joined into the largest
 * possible rectangles, and only outer edges are drawn.
 */
record RegionMesh(int epoch, long region, @Nullable ByteBuffer[] quads, @Nullable ByteBuffer[] lines) {
	/** Drawn in this order, both arrays are indexed by it. */
	enum Layer {
		CAVES(Feature.CAVES), SCULK(Feature.SCULK), CHESTS(Feature.CHESTS), BARRELS(Feature.BARRELS), SCULK_BLOCKS(Feature.SCULK_BLOCKS),
		SPAWNERS(Feature.SPAWNERS), PORTALS(Feature.PORTALS), CROPS(Feature.CROPS), BLOCK_SEARCH(Feature.BLOCK_SEARCH);

		static final Layer[] VALUES = values();
		final Feature feature;

		Layer(Feature feature) {
			this.feature = feature;
		}
	}

	static final int VERTEX_SIZE = 16;
	private static final int REGION_SHIFT = 2;
	private static final int REGION_CHUNKS = 1 << REGION_SHIFT;

	private static final int SCULK_FILL_ALPHA = 0x38;
	private static final int CAVE_FILL_ALPHA = 0x30;
	private static final int LINE_ALPHA = 0x90;
	private static final int BLOCK_FILL_ALPHA = 0x80;

	static long regionOfChunk(int chunkX, int chunkZ) {
		return ChunkPos.asLong(chunkX >> REGION_SHIFT, chunkZ >> REGION_SHIFT);
	}

	static int originX(long region) {
		return ChunkPos.getX(region) << REGION_SHIFT + 4;
	}

	static int originZ(long region) {
		return ChunkPos.getZ(region) << REGION_SHIFT + 4;
	}

	boolean isEmpty() {
		return Arrays.stream(quads).allMatch(Objects::isNull) && Arrays.stream(lines).allMatch(Objects::isNull);
	}

	static RegionMesh build(int epoch, long region, Long2ObjectOpenHashMap<SectionData> sections) {
		Vertices[] quads = new Vertices[Layer.VALUES.length];
		Vertices[] lines = new Vertices[Layer.VALUES.length];
		Arrays.setAll(quads, i -> new Vertices());
		Arrays.setAll(lines, i -> new Vertices());
		int firstX = ChunkPos.getX(region) << REGION_SHIFT;
		int firstZ = ChunkPos.getZ(region) << REGION_SHIFT;

		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;

		for (long key : sections.keySet()) {
			int dx = SectionPos.x(key) - firstX;
			int dz = SectionPos.z(key) - firstZ;

			if (dx >= -1 && dx <= REGION_CHUNKS && dz >= -1 && dz <= REGION_CHUNKS) {
				minY = Math.min(minY, SectionPos.y(key));
				maxY = Math.max(maxY, SectionPos.y(key));
			}
		}

		Padded cells = new Padded();

		for (int cx = 0; cx < REGION_CHUNKS && minY <= maxY; cx++) {
			for (int cz = 0; cz < REGION_CHUNKS; cz++) {
				// One section above the highest: it owns the edges lying exactly on its lower side.
				for (int sy = minY; sy <= maxY + 1; sy++) {
					int sx = firstX + cx;
					int sz = firstZ + cz;

					int x = cx << 4;
					int y = sy << 4;
					int z = cz << 4;
					SectionData data = sections.get(SectionPos.asLong(sx, sy, sz));

					if (cells.load(sections, sx, sy, sz, SectionData::sculk)) {
						addEdges(lines[Layer.SCULK.ordinal()], cells, x, y, z, Palette.SCULK.rgb());

						if (data != null && data.sculk() != null) {
							addFaces(quads[Layer.SCULK.ordinal()], cells, x, y, z, Palette.SCULK.rgb(), SCULK_FILL_ALPHA, false);
						}
					}

					if (cells.load(sections, sx, sy, sz, SectionData::searched)) {
						addEdges(lines[Layer.BLOCK_SEARCH.ordinal()], cells, x, y, z, Palette.BLOCK_SEARCH.rgb());

						if (data != null && data.searched() != null) {
							addFaces(quads[Layer.BLOCK_SEARCH.ordinal()], cells, x, y, z, Palette.BLOCK_SEARCH.rgb(), BLOCK_FILL_ALPHA, false);
						}
					}

					// Caves have no outline (far too many lines): each side gets its own shade instead.
					if (data != null && data.caves() != null && cells.load(sections, sx, sy, sz, SectionData::caves)) {
						addFaces(quads[Layer.CAVES.ordinal()], cells, x, y, z, Palette.CAVES.rgb(), CAVE_FILL_ALPHA, true);
					}

					if (data != null) {
						for (int box : data.boxes()) {
							BlockKind kind = BlockKind.VALUES[box >> 12];
							int layer = kind.layer.ordinal();
							addBox(quads[layer], lines[layer], x + (box & 15), y + (box >> 8 & 15), z + (box >> 4 & 15),
									1.0F, kind.height, 1.0F, kind.color.rgb(), BLOCK_FILL_ALPHA);
						}
					}
				}
			}
		}

		return new RegionMesh(epoch, region, finish(quads), finish(lines));
	}

	private static @Nullable ByteBuffer[] finish(Vertices[] vertices) {
		return Arrays.stream(vertices).map(Vertices::finish).toArray(ByteBuffer[]::new);
	}

	/** Cells of one section plus one cell of margin on every side, unpacked for fast access. */
	private static final class Padded {
		private static final int SIZE = 18;
		/** Distance in the array between two neighbours along X, Y and Z. */
		private static final int[] STRIDE = {1, SIZE * SIZE, SIZE};
		private static final int ORIGIN = 1 + SIZE + SIZE * SIZE;

		private final boolean[] cells = new boolean[SIZE * SIZE * SIZE];

		/** Returns false when nothing in or just below this section can produce geometry. */
		boolean load(Long2ObjectOpenHashMap<SectionData> sections, int sx, int sy, int sz, Function<SectionData, long @Nullable []> layer) {
			long[][] near = new long[27][];
			boolean relevant = false;

			for (int i = 0; i < 27; i++) {
				int dx = i % 3 - 1;
				int dz = i / 3 % 3 - 1;
				int dy = i / 9 - 1;
				SectionData data = sections.get(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
				near[i] = data == null ? null : layer.apply(data);
				relevant |= near[i] != null && dx <= 0 && dy <= 0 && dz <= 0;
			}

			if (!relevant) {
				return false;
			}

			int out = 0;

			for (int y = -1; y <= 16; y++) {
				for (int z = -1; z <= 16; z++) {
					int row = ((z >> 4) + 1) * 3 + ((y >> 4) + 1) * 9;
					int first = (z & 15) << 4 | (y & 15) << 8;

					for (int x = -1; x <= 16; x++) {
						long[] bits = near[(x >> 4) + 1 + row];
						int index = first | x & 15;
						cells[out++] = bits != null && (bits[index >> 6] >>> index & 1L) != 0;
					}
				}
			}

			return true;
		}

		/** Array index of the cell at (axis, next axis, axis after that). */
		static int index(int axis, int a, int b, int c) {
			return ORIGIN + a * STRIDE[axis] + b * STRIDE[(axis + 1) % 3] + c * STRIDE[(axis + 2) % 3];
		}
	}

	/** Greedy meshing: exposed faces in the same plane are merged into rectangles. */
	private static void addFaces(Vertices out, Padded cells, int x, int y, int z, int baseColor, int alpha, boolean shaded) {
		boolean[] mask = new boolean[256];

		for (int axis = 0; axis < 3; axis++) {
			for (int side = 0; side <= 1; side++) {
				int color = shaded ? shade(baseColor, axis == 1 ? side == 1 ? 1.0F : 0.45F : axis == 0 ? 0.8F : 0.62F) : baseColor;

				int toNeighbour = side == 1 ? Padded.STRIDE[axis] : -Padded.STRIDE[axis];
				int strideB = Padded.STRIDE[(axis + 1) % 3];

				for (int a = 0; a < 16; a++) {
					boolean any = false;

					for (int c = 0; c < 16; c++) {
						int cell = Padded.index(axis, a, 0, c);

						for (int b = 0; b < 16; b++, cell += strideB) {
							boolean exposed = cells.cells[cell] && !cells.cells[cell + toNeighbour];
							mask[b | c << 4] = exposed;
							any |= exposed;
						}
					}

					if (any) {
						addMergedFaces(out, mask, axis, side, a + side, x, y, z, color, alpha);
					}
				}
			}
		}
	}

	private static int shade(int color, float factor) {
		return (int) ((color >> 16 & 255) * factor) << 16 | (int) ((color >> 8 & 255) * factor) << 8 | (int) ((color & 255) * factor);
	}

	private static void addMergedFaces(Vertices out, boolean[] mask, int axis, int side, int plane, int x, int y, int z,
			int color, int alpha) {
		for (int c = 0; c < 16; c++) {
			for (int b = 0; b < 16; b++) {
				if (!mask[b | c << 4]) {
					continue;
				}

				int endB = b + 1;

				while (endB < 16 && mask[endB | c << 4]) {
					endB++;
				}

				int endC = c + 1;

				grow:
				while (endC < 16) {
					for (int i = b; i < endB; i++) {
						if (!mask[i | endC << 4]) {
							break grow;
						}
					}

					endC++;
				}

				for (int j = c; j < endC; j++) {
					for (int i = b; i < endB; i++) {
						mask[i | j << 4] = false;
					}
				}

				addQuad(out, axis, side == 1, plane, b, c, endB, endC, x, y, z, color, alpha);
			}
		}
	}

	/** Counter-clockwise seen from outside, so that back faces are culled. */
	static void addQuad(Vertices out, int axis, boolean positive, float a, float b0, float c0, float b1, float c1,
			float x, float y, float z, int color, int alpha) {
		if (positive) {
			out.add(axis, a, b0, c0, x, y, z, color, alpha);
			out.add(axis, a, b1, c0, x, y, z, color, alpha);
			out.add(axis, a, b1, c1, x, y, z, color, alpha);
			out.add(axis, a, b0, c1, x, y, z, color, alpha);
		} else {
			out.add(axis, a, b0, c0, x, y, z, color, alpha);
			out.add(axis, a, b0, c1, x, y, z, color, alpha);
			out.add(axis, a, b1, c1, x, y, z, color, alpha);
			out.add(axis, a, b1, c0, x, y, z, color, alpha);
		}
	}

	/** Draws outward edges only (one filled cell out of the four around the edge, or two diagonal ones). */
	private static void addEdges(Vertices out, Padded cells, int x, int y, int z, int color) {
		for (int axis = 0; axis < 3; axis++) {
			for (int c = 0; c < 16; c++) {
				for (int b = 0; b < 16; b++) {
					int start = -1;

					for (int a = 0; a <= 16; a++) {
						boolean edge = a < 16 && isEdge(cells, axis, a, b, c);

						if (edge && start < 0) {
							start = a;
						} else if (!edge && start >= 0) {
							out.add(axis, start, b, c, x, y, z, color, LINE_ALPHA);
							out.add(axis, a, b, c, x, y, z, color, LINE_ALPHA);
							start = -1;
						}
					}
				}
			}
		}
	}

	private static boolean isEdge(Padded cells, int axis, int a, int b, int c) {
		int cell = Padded.index(axis, a, b, c);
		int strideB = Padded.STRIDE[(axis + 1) % 3];
		int strideC = Padded.STRIDE[(axis + 2) % 3];
		boolean near = cells.cells[cell];
		boolean lowB = cells.cells[cell - strideB];
		boolean lowC = cells.cells[cell - strideC];
		boolean lowBoth = cells.cells[cell - strideB - strideC];
		int count = (near ? 1 : 0) + (lowB ? 1 : 0) + (lowC ? 1 : 0) + (lowBoth ? 1 : 0);
		return count == 1 || count == 2 && near == lowBoth;
	}

	static void addBox(Vertices quads, Vertices lines, float bx, float by, float bz, float sizeX, float sizeY, float sizeZ, int color, int fillAlpha) {
		float[] size = {sizeX, sizeY, sizeZ};

		for (int axis = 0; axis < 3; axis++) {
			float sizeA = size[axis];
			float sizeB = size[(axis + 1) % 3];
			float sizeC = size[(axis + 2) % 3];
			addQuad(quads, axis, false, 0, 0, 0, sizeB, sizeC, bx, by, bz, color, fillAlpha);
			addQuad(quads, axis, true, sizeA, 0, 0, sizeB, sizeC, bx, by, bz, color, fillAlpha);

			for (int i = 0; i < 4; i++) {
				float b = (i & 1) * sizeB;
				float c = (i >> 1) * sizeC;
				lines.add(axis, 0, b, c, bx, by, bz, color, 0xFF);
				lines.add(axis, sizeA, b, c, bx, by, bz, color, 0xFF);
			}
		}
	}

	/** Growing direct buffer in the POSITION_COLOR vertex format. */
	static final class Vertices {
		private @Nullable ByteBuffer buffer;

		/** (a, b, c) are coordinates along axis, axis + 1 and axis + 2; (x, y, z) is an offset. */
		void add(int axis, float a, float b, float c, float x, float y, float z, int rgb, int alpha) {
			if (buffer == null) {
				buffer = allocate(256 * VERTEX_SIZE);
			} else if (buffer.remaining() < VERTEX_SIZE) {
				buffer = allocate(buffer.capacity() * 2).put(buffer.flip());
			}

			buffer.putFloat(x + (axis == 0 ? a : axis == 1 ? c : b));
			buffer.putFloat(y + (axis == 0 ? b : axis == 1 ? a : c));
			buffer.putFloat(z + (axis == 0 ? c : axis == 1 ? b : a));
			buffer.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) alpha);
		}

		private static ByteBuffer allocate(int size) {
			return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
		}

		@Nullable ByteBuffer finish() {
			return buffer == null ? null : buffer.flip();
		}
	}
}
