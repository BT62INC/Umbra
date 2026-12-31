package umbra.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Area where each beacon gives its effects, from the size of its pyramid. */
final class Beacons {
	private static final int REFRESH_TICKS = 20;
	private static final List<AABB> AREAS = new ArrayList<>();
	private static int refreshIn;

	private Beacons() {
	}

	static void tick(Minecraft client) {
		if (client.level == null || !Feature.BEACONS.enabled()) {
			AREAS.clear();
			refreshIn = 0;
			return;
		}

		if (refreshIn-- > 0) {
			return;
		}

		refreshIn = REFRESH_TICKS;
		AREAS.clear();

		for (LevelChunk chunk : HighlightTracker.INSTANCE.loadedChunks()) {
			chunk.getBlockEntities().forEach((pos, entity) -> {
				int levels = entity instanceof BeaconBlockEntity && chunk.getLevel() == client.level ? levels(client.level, pos) : 0;

				if (levels > 0) {
					// Same as BeaconBlockEntity.applyEffects().
					AREAS.add(new AABB(pos).inflate(levels * 10 + 10).expandTowards(0, client.level.getHeight(), 0));
				}
			});
		}
	}

	/** Same as BeaconBlockEntity.updateBase(). */
	private static int levels(ClientLevel level, BlockPos beacon) {
		for (int depth = 1; depth <= 4; depth++) {
			for (BlockPos pos : BlockPos.betweenClosed(beacon.offset(-depth, -depth, -depth), beacon.offset(depth, -depth, depth))) {
				if (!level.getBlockState(pos).is(BlockTags.BEACON_BASE_BLOCKS)) {
					return depth - 1;
				}
			}
		}

		return 4;
	}

	static void build(Minecraft client, Vec3 camera, RegionMesh.Vertices quads, RegionMesh.Vertices lines) {
		if (client.player == null) {
			return;
		}

		int color = Palette.BEACONS.rgb();
		double feet = client.player.getPosition(client.getDeltaTracker().getGameTimeDeltaPartialTick(false)).y + 0.05;

		for (AABB area : AREAS) {
			AABB box = area.move(camera.scale(-1));
			RegionMesh.addBox(quads, lines, (float) box.minX, (float) box.minY, (float) box.minZ,
					(float) box.getXsize(), (float) box.getYsize(), (float) box.getZsize(), color, 0x0C);

			// The limit at the height of the player, where it is useful.
			if (feet > area.minY && feet < area.maxY) {
				float y = (float) (feet - camera.y);
				float[][] corners = {{(float) box.minX, (float) box.minZ}, {(float) box.maxX, (float) box.minZ}, {(float) box.maxX, (float) box.maxZ},
						{(float) box.minX, (float) box.maxZ}};

				for (int i = 0; i < 4; i++) {
					float[] from = corners[i];
					float[] to = corners[(i + 1) % 4];
					lines.add(0, from[0], y, from[1], 0, 0, 0, color, 0xFF);
					lines.add(0, to[0], y, to[1], 0, 0, 0, color, 0xFF);
				}
			}
		}
	}
}
