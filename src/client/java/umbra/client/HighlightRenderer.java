package umbra.client;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Stream;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;

/** Uploads finished region meshes once, then draws them each frame without any depth test. */
public final class HighlightRenderer {
	private static final RenderPipeline FILL = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
			.withLocation(UmbraClient.id("pipeline/fill_through_walls"))
			.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
			.build());
	private static final RenderPipeline LINES = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
			.withLocation(UmbraClient.id("pipeline/lines_through_walls"))
			.withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINES)
			.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
			.withCull(false)
			.build());

	/** For marks on the floor: hidden by what is in front of them, unlike the rest. */
	private static final RenderPipeline VISIBLE_FILL = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
			.withLocation(UmbraClient.id("pipeline/fill_visible"))
			.build());

	private static final int MAX_UPLOADS_PER_FRAME = 8;
	private static final Vector4f WHITE = new Vector4f(1.0F);
	private static final Vector3f NO_OFFSET = new Vector3f();
	private static final Matrix4f NO_TEXTURE_MATRIX = new Matrix4f();

	private static final ConcurrentLinkedQueue<RegionMesh> UPLOADS = new ConcurrentLinkedQueue<>();
	private static final Long2ObjectOpenHashMap<GpuRegion> REGIONS = new Long2ObjectOpenHashMap<>();
	private static int epoch;
	private static @Nullable GpuMesh spawnZones;
	private static BlockPos spawnZonesOrigin = BlockPos.ZERO;

	private HighlightRenderer() {
	}

	private record GpuMesh(GpuBuffer buffer, int vertexCount) {
		static @Nullable GpuMesh upload(@Nullable ByteBuffer vertices) {
			if (vertices == null) {
				return null;
			}

			int count = vertices.remaining() / RegionMesh.VERTEX_SIZE;
			return new GpuMesh(RenderSystem.getDevice().createBuffer(() -> "Umbra region", GpuBuffer.USAGE_VERTEX, vertices), count);
		}
	}

	private record GpuRegion(@Nullable GpuMesh[] quads, @Nullable GpuMesh[] lines) {
		static GpuRegion upload(RegionMesh mesh) {
			return new GpuRegion(Arrays.stream(mesh.quads()).map(GpuMesh::upload).toArray(GpuMesh[]::new),
					Arrays.stream(mesh.lines()).map(GpuMesh::upload).toArray(GpuMesh[]::new));
		}

		void close() {
			Stream.concat(Arrays.stream(quads), Arrays.stream(lines)).filter(Objects::nonNull).forEach(mesh -> mesh.buffer().close());
		}
	}

	private record Draw(GpuMesh mesh, GpuBufferSlice transform) {
	}

	/** Called by the worker thread. */
	static void submit(RegionMesh mesh) {
		UPLOADS.add(mesh);
	}

	/** Meshes built before this epoch are ignored. */
	static void setEpoch(int newEpoch) {
		epoch = newEpoch;
	}

	static void clear() {
		REGIONS.values().forEach(GpuRegion::close);
		REGIONS.clear();
	}

	/** Number of regions on screen or about to be, for the automated test. */
	public static int regionCount() {
		return REGIONS.size();
	}

	public static boolean uploadsPending() {
		return !UPLOADS.isEmpty();
	}

	private static void upload() {
		for (int done = 0; done < MAX_UPLOADS_PER_FRAME; ) {
			RegionMesh mesh = UPLOADS.poll();

			if (mesh == null) {
				return;
			}

			if (mesh.epoch() != epoch) {
				continue;
			}

			GpuRegion previous = mesh.isEmpty() ? REGIONS.remove(mesh.region()) : REGIONS.put(mesh.region(), GpuRegion.upload(mesh));

			if (previous != null) {
				previous.close();
			}

			done++;
		}
	}

	private static void updateSpawnZones() {
		SpawnZones.Mesh mesh = SpawnZones.takeFinished();

		if (spawnZones != null && (mesh != null || !Feature.SPAWN_ZONES.enabled() || Minecraft.getInstance().level == null)) {
			spawnZones.buffer().close();
			spawnZones = null;
		}

		if (mesh != null) {
			spawnZones = GpuMesh.upload(mesh.quads());
			spawnZonesOrigin = mesh.origin();
		}
	}

	static void render(WorldRenderContext context) {
		upload();
		updateSpawnZones();
		Vec3 camera = context.worldState().cameraRenderState.pos;
		List<List<Draw>> quads = new ArrayList<>();
		List<List<Draw>> lines = new ArrayList<>();

		for (RegionMesh.Layer layer : RegionMesh.Layer.VALUES) {
			quads.add(new ArrayList<>());
			lines.add(new ArrayList<>());
		}

		for (Long2ObjectMap.Entry<GpuRegion> entry : REGIONS.long2ObjectEntrySet()) {
			GpuRegion region = entry.getValue();
			// Subtract in double precision: coordinates can be huge far from spawn.
			GpuBufferSlice transform = transform((float) (RegionMesh.originX(entry.getLongKey()) - camera.x), (float) -camera.y,
					(float) (RegionMesh.originZ(entry.getLongKey()) - camera.z));

			for (RegionMesh.Layer layer : RegionMesh.Layer.VALUES) {
				if (layer.feature.enabled()) {
					add(quads.get(layer.ordinal()), region.quads()[layer.ordinal()], transform);
					add(lines.get(layer.ordinal()), region.lines()[layer.ordinal()], transform);
				}
			}
		}

		RegionMesh.Vertices entityQuads = new RegionMesh.Vertices();
		RegionMesh.Vertices entityLines = new RegionMesh.Vertices();
		EntityHighlights.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		WardenAlert.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		ItemSearch.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		PlayerSearch.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		Explosions.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		BaseFinder.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		Beacons.build(Minecraft.getInstance(), camera, entityQuads, entityLines);
		Trail.build(camera, entityLines);
		GpuMesh entityQuadMesh = GpuMesh.upload(entityQuads.finish());
		GpuMesh entityLineMesh = GpuMesh.upload(entityLines.finish());

		if (entityLineMesh != null) {
			GpuBufferSlice transform = transform(0, 0, 0);
			quads.add(new ArrayList<>());
			lines.add(new ArrayList<>());
			add(quads.getLast(), entityQuadMesh, transform);
			add(lines.getLast(), entityLineMesh, transform);
		}

		List<Draw> floor = new ArrayList<>();

		if (spawnZones != null) {
			add(floor, spawnZones, transform((float) (spawnZonesOrigin.getX() - camera.x), (float) (spawnZonesOrigin.getY() - camera.y),
					(float) (spawnZonesOrigin.getZ() - camera.z)));
		}

		int maxVertices = Math.max(maxVertices(floor), quads.stream().mapToInt(HighlightRenderer::maxVertices).max().orElse(0));

		if (maxVertices == 0 && lines.stream().allMatch(List::isEmpty)) {
			return;
		}

		RenderSystem.AutoStorageIndexBuffer quadIndices = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
		GpuBuffer indices = quadIndices.getBuffer(Math.max(6, maxVertices / 4 * 6));
		RenderTarget target = Minecraft.getInstance().getMainRenderTarget();

		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Umbra",
				target.getColorTextureView(), OptionalInt.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
			drawQuads(pass, VISIBLE_FILL, floor, indices, quadIndices.type());

			for (int i = 0; i < quads.size(); i++) {
				drawQuads(pass, FILL, quads.get(i), indices, quadIndices.type());
				drawLines(pass, lines.get(i));
			}
		}

		if (entityQuadMesh != null) {
			entityQuadMesh.buffer().close();
		}

		if (entityLineMesh != null) {
			entityLineMesh.buffer().close();
		}
	}

	private static GpuBufferSlice transform(float x, float y, float z) {
		return RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(RenderSystem.getModelViewMatrix()).translate(x, y, z),
				WHITE, NO_OFFSET, NO_TEXTURE_MATRIX);
	}

	private static void add(List<Draw> draws, @Nullable GpuMesh mesh, GpuBufferSlice transform) {
		if (mesh != null) {
			draws.add(new Draw(mesh, transform));
		}
	}

	private static int maxVertices(List<Draw> draws) {
		int max = 0;

		for (Draw draw : draws) {
			max = Math.max(max, draw.mesh().vertexCount());
		}

		return max;
	}

	private static void drawQuads(RenderPass pass, RenderPipeline pipeline, List<Draw> draws, GpuBuffer indices, VertexFormat.IndexType indexType) {
		if (draws.isEmpty()) {
			return;
		}

		pass.setPipeline(pipeline);
		RenderSystem.bindDefaultUniforms(pass);
		pass.setIndexBuffer(indices, indexType);

		for (Draw draw : draws) {
			pass.setUniform("DynamicTransforms", draw.transform());
			pass.setVertexBuffer(0, draw.mesh().buffer());
			pass.drawIndexed(0, 0, draw.mesh().vertexCount() / 4 * 6, 1);
		}
	}

	private static void drawLines(RenderPass pass, List<Draw> draws) {
		if (draws.isEmpty()) {
			return;
		}

		pass.setPipeline(LINES);
		RenderSystem.bindDefaultUniforms(pass);

		for (Draw draw : draws) {
			pass.setUniform("DynamicTransforms", draw.transform());
			pass.setVertexBuffer(0, draw.mesh().buffer());
			pass.draw(0, draw.mesh().vertexCount());
		}
	}
}
