package umbra.client;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Storage, villager, horse or player under the crosshair. */
sealed interface LookTarget {
	Component name();

	record Block(ResourceKey<Level> dimension, BlockPos pos, Component name) implements LookTarget { }

	/** Every ender chest holds the same items. */
	record EnderChest(Component name) implements LookTarget { }

	record StorageEntity(ResourceKey<Level> dimension, UUID id, Component name) implements LookTarget { }

	record Villager(ResourceKey<Level> dimension, UUID id, AbstractVillager entity, Component name) implements LookTarget { }

	record Creature(ResourceKey<Level> dimension, UUID id, LivingEntity entity, Component name) implements LookTarget { }

	/** Looks from the camera, so it also works in freecam. */
	static @Nullable LookTarget find(Minecraft client) {
		Camera camera = client.gameRenderer.getMainCamera();
		Vec3 from = camera.position();
		Vec3 to = from.add(new Vec3(camera.forwardVector()).scale(Distance.LOOK.value()));
		BlockHitResult block = client.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player));
		boolean hitsBlock = block.getType() == HitResult.Type.BLOCK;
		Vec3 end = hitsBlock ? block.getLocation() : to;
		EntityHitResult entity = ProjectileUtil.getEntityHitResult(client.player, from, end, new AABB(from, end).inflate(1),
				candidate -> !candidate.isSpectator() && candidate.isPickable(), from.distanceToSqr(end));

		if (entity != null) {
			return of(entity.getEntity());
		}

		return hitsBlock ? of(client.level, block.getBlockPos()) : null;
	}

	static @Nullable LookTarget of(Entity entity) {
		ResourceKey<Level> dimension = entity.level().dimension();

		if (entity instanceof AbstractVillager villager) {
			return Feature.VILLAGER_INFO.enabled() ? new Villager(dimension, entity.getUUID(), villager, entity.getName()) : null;
		}

		if (entity instanceof AbstractHorse horse && Feature.HORSE_INFO.enabled()) {
			return new Creature(dimension, entity.getUUID(), horse, entity.getName());
		} else if (entity instanceof Player player && Feature.GEAR_INFO.enabled()) {
			return new Creature(dimension, entity.getUUID(), player, entity.getName());
		}

		return entity instanceof ContainerEntity && Feature.CONTAINER_INFO.enabled()
				? new StorageEntity(dimension, entity.getUUID(), entity.getName()) : null;
	}

	static @Nullable LookTarget of(Level level, BlockPos pos) {
		if (!Feature.CONTAINER_INFO.enabled()) {
			return null;
		}

		BlockState state = level.getBlockState(pos);
		var blockEntity = level.getBlockEntity(pos);

		if (blockEntity instanceof EnderChestBlockEntity) {
			return new EnderChest(state.getBlock().getName());
		}

		return blockEntity instanceof Container ? new Block(level.dimension(), pos.immutable(), state.getBlock().getName()) : null;
	}

	/** The block, and the other half of a double chest. */
	static List<BlockPos> halves(BlockState state, BlockPos pos) {
		return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
				? List.of(pos, ChestBlock.getConnectedBlockPos(pos, state)) : List.of(pos);
	}
}
