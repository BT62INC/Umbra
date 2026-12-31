package umbra.client;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.warden.AngerLevel;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;

/**
 * Mobs that are after the player. In singleplayer their target is read from the world. A server only tells that some mobs are attacking,
 * not whom (guardians aside), so there it is a guess: attacking, and looking this way.
 */
final class MobTargets {
	private static final int REFRESH_TICKS = 5;
	private static final double RANGE = 64;
	private static final double LOOKING_AT = 0.85;

	private static IntSet hunters = new IntOpenHashSet();
	private static int refreshIn;

	private MobTargets() {
	}

	static boolean isHunting(Entity entity) {
		return hunters.contains(entity.getId());
	}

	static void tick(Minecraft client) {
		if (client.level == null || client.player == null || !Feature.TARGETING.enabled()) {
			hunters = new IntOpenHashSet();
			refreshIn = 0;
			return;
		}

		if (refreshIn-- > 0) {
			return;
		}

		refreshIn = REFRESH_TICKS;
		IntegratedServer server = client.getSingleplayerServer();

		if (server == null) {
			IntSet found = new IntOpenHashSet();

			for (Entity entity : client.level.entitiesForRendering()) {
				if (entity instanceof Mob mob && mob.isAlive() && mob.closerThan(client.player, RANGE) && seemsToHunt(client, mob)) {
					found.add(mob.getId());
				}
			}

			hunters = found;
			return;
		}

		var id = client.player.getUUID();
		server.execute(() -> {
			var player = server.getPlayerList().getPlayer(id);

			if (player == null) {
				return;
			}

			IntSet found = new IntOpenHashSet();

			for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE), mob -> mob.isAlive() && mob.getTarget() == player)) {
				found.add(mob.getId());
			}

			client.execute(() -> hunters = Feature.TARGETING.enabled() ? found : new IntOpenHashSet());
		});
	}

	private static boolean seemsToHunt(Minecraft client, Mob mob) {
		if (mob instanceof Guardian guardian) {
			return guardian.getActiveAttackTarget() == client.player;
		}

		boolean attacking = mob.isAggressive() || switch (mob) {
			case Creeper creeper -> creeper.getSwellDir() > 0;
			case EnderMan enderman -> enderman.isCreepy();
			case Ghast ghast -> ghast.isCharging();
			case Vex vex -> vex.isCharging();
			case Warden warden -> warden.getClientAngerLevel() >= AngerLevel.ANGRY.getMinimumAnger();
			case NeutralMob neutral -> neutral.isAngry();
			default -> false;
		};
		Vec3 toPlayer = client.player.getEyePosition().subtract(mob.getEyePosition()).normalize();
		return attacking && mob.calculateViewVector(mob.getXRot(), mob.getYHeadRot()).dot(toPlayer) > LOOKING_AT;
	}
}
