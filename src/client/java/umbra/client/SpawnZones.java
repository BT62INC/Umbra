package umbra.client;

import java.nio.ByteBuffer;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.state.BlockState;

/** Marks the floor around the player where hostile mobs can appear: red at any time, yellow at night only. */
final class SpawnZones {
	private static final int RADIUS = 16;
	private static final int HEIGHT = 8;
	/** The area is read a few slices per tick, so that no tick gets long. */
	private static final int SLICES_PER_TICK = 3;
	/** How much darker the sky gets at midnight. */
	private static final int NIGHT_DARKNESS = 11;
	private static final int ALWAYS_COLOR = 0xFF3030;
	private static final int NIGHT_COLOR = 0xFFE040;

	/** Vertices relative to the origin, null when there is nothing to draw. */
	record Mesh(BlockPos origin, @Nullable ByteBuffer quads) {
	}

	private static @Nullable Mesh finished;
	private static @Nullable ClientLevel level;
	private static BlockPos origin = BlockPos.ZERO;
	private static RegionMesh.Vertices quads = new RegionMesh.Vertices();
	private static int nextSlice;

	private SpawnZones() {
	}

	/** The result of the last complete scan, only once. */
	static @Nullable Mesh takeFinished() {
		Mesh mesh = finished;
		finished = null;
		return mesh;
	}

	static void tick(Minecraft client) {
		if (client.level == null || client.player == null || !Feature.SPAWN_ZONES.enabled()) {
			level = null;
			finished = null;
			return;
		}

		if (level != client.level) {
			level = client.level;
			nextSlice = 0;
		}

		if (nextSlice == 0) {
			origin = client.player.blockPosition().offset(-RADIUS, -HEIGHT, -RADIUS);
			quads = new RegionMesh.Vertices();
		}

		for (int i = 0; i < SLICES_PER_TICK && nextSlice <= 2 * RADIUS; i++) {
			scanSlice(level, nextSlice++);
		}

		if (nextSlice > 2 * RADIUS) {
			nextSlice = 0;
			finished = new Mesh(origin, quads.finish());
		}
	}

	private static void scanSlice(ClientLevel level, int x) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
		int blockLightLimit = level.dimensionType().monsterSpawnBlockLightLimit();
		int lightLimit = level.dimensionType().monsterSpawnLightTest().getMaxValue();

		for (int z = 0; z <= 2 * RADIUS; z++) {
			for (int y = 0; y <= 2 * HEIGHT; y++) {
				pos.setWithOffset(origin, x, y, z);
				BlockState state = level.getBlockState(pos);

				if (!canStandIn(level, pos, state)) {
					continue;
				}

				int blockLight = level.getBrightness(LightLayer.BLOCK, pos);
				int skyLight = level.getBrightness(LightLayer.SKY, pos);

				if (blockLight > blockLightLimit || Math.max(blockLight, skyLight - NIGHT_DARKNESS) > lightLimit) {
					continue;
				}

				next.setWithOffset(pos, Direction.DOWN);

				if (!level.getBlockState(next).isValidSpawn(level, next, EntityType.ZOMBIE)) {
					continue;
				}

				next.setWithOffset(pos, Direction.UP);

				if (canStandIn(level, next, level.getBlockState(next))) {
					// On top of carpets and thin snow.
					double thickness = state.isAir() ? 0 : state.getShape(level, pos).max(Direction.Axis.Y);
					float height = y + 0.02F + (thickness > 0 && thickness < 0.3 ? (float) thickness : 0);
					boolean always = Math.max(blockLight, skyLight) <= lightLimit;
					RegionMesh.addQuad(quads, 1, true, 0, 0.08F, 0.08F, 0.92F, 0.92F, x, height, z, always ? ALWAYS_COLOR : NIGHT_COLOR, 0x70);
				}
			}
		}
	}

	private static boolean canStandIn(ClientLevel level, BlockPos pos, BlockState state) {
		return state.isAir() || NaturalSpawner.isValidEmptySpawnBlock(level, pos, state, state.getFluidState(), EntityType.ZOMBIE);
	}
}
