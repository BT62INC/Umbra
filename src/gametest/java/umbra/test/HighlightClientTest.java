package umbra.test;

import java.util.Arrays;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import umbra.client.Category;
import umbra.client.Feature;
import umbra.client.HighlightRenderer;
import umbra.client.HighlightTracker;
import umbra.client.RadialMenuScreen;
import umbra.client.UmbraClient;

/** Runs in a real client: presses the real keys and takes screenshots. */
@SuppressWarnings("UnstableApiUsage")
public class HighlightClientTest implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("umbra-test");

	@Override
	public void runTest(ClientGameTestContext context) {
		if ("natural".equals(System.getProperty("umbra.test"))) {
			naturalDeepDark(context);
		} else {
			builtCave(context);
		}
	}

	private static void builtCave(ClientGameTestContext context) {
		try (TestSingleplayerContext game = context.worldBuilder().create()) {
			var server = game.getServer();
			server.runCommand("gamemode spectator @a");
			// A closed stone hill with a cave inside, across several chunk sections and chunks.
			server.runCommand("fill -12 -60 4 12 -44 30 stone");
			server.runCommand("fill -10 -58 6 10 -52 28 air");
			server.runCommand("fill -8 -59 8 8 -59 26 sculk");
			server.runCommand("setblock 0 -58 12 sculk_shrieker");
			server.runCommand("setblock -5 -58 12 sculk_catalyst");
			server.runCommand("setblock 5 -58 14 chest");
			server.runCommand("setblock 5 -58 16 barrel");
			server.runCommand("setblock 5 -58 18 ender_chest");
			server.runCommand("setblock 5 -58 20 trapped_chest");
			server.runCommand("summon chest_minecart 0 -58 18");
			server.runCommand("summon hopper_minecart -2 -58 20");
			server.runCommand("summon minecart -4 -58 22");
			server.runCommand("tp @a 14 -38 -6 35 38");
			game.getClientWorld().waitForChunksRender();
			context.waitTicks(20);
			check(regions(context) == 0, "nothing is scanned while off");

			// A quick tap must not toggle anything, and the menu must not stay open.
			context.getInput().pressKey(UmbraClient.MENU);
			context.waitTicks(3);
			check(context.<Boolean, RuntimeException>computeOnClient(client -> client.screen == null), "a tap closes the menu");
			check(enabledCount(context) == 0, "a tap toggles nothing");

			openMenu(context);
			aim(context, Feature.CHESTS);
			context.takeScreenshot("1-menu");
			context.getInput().releaseKey(UmbraClient.MENU);
			context.waitTicks(2);
			check(enabled(context, Feature.CHESTS) && enabledCount(context) == 1, "releasing the key picks the entry");
			check(context.<Boolean, RuntimeException>computeOnClient(client -> client.screen == null), "menu closed");
			settle(context);
			context.takeScreenshot("2-containers");

			// Several entries with clicks; releasing afterwards must not toggle again.
			openMenu(context);
			for (Feature feature : new Feature[] {Feature.SCULK, Feature.SCULK_BLOCKS}) {
				aim(context, feature);
				context.getInput().pressMouse(0);
				context.waitTick();
			}
			context.takeScreenshot("3-menu-clicked");
			context.getInput().releaseKey(UmbraClient.MENU);
			settle(context);
			check(enabled(context, Feature.SCULK) && enabled(context, Feature.SCULK_BLOCKS) && enabledCount(context) == 3, "clicks pick several entries");
			context.takeScreenshot("4-sculk-and-containers");

			choose(context, Feature.SCULK);
			choose(context, Feature.SCULK_BLOCKS);
			choose(context, Feature.CHESTS);
			check(enabledCount(context) == 0 && regions(context) == 0, "off clears everything");

			choose(context, Feature.CAVES);
			settle(context);
			check(regions(context) > 0, "cave found");
			context.takeScreenshot("5-cave");
			server.runCommand("fill -10 -59 6 10 -52 28 stone");
			context.waitTicks(5);
			settle(context);
			check(regions(context) == 0, "filled cave disappears");
			choose(context, Feature.CAVES);

			// Another player, seen by the client only.
			context.runOnClient(client -> {
				RemotePlayer other = new RemotePlayer(client.level, new GameProfile(UUID.randomUUID(), "Steve"));
				other.snapTo(2, -60, 40, 0, 0);
				client.level.addEntity(other);
			});
			choose(context, Feature.PLAYERS);
			context.waitTicks(5);
			context.takeScreenshot("6-player-tracker");
			choose(context, Feature.PLAYERS);

			// Unloaded chunks are forgotten, reloaded ones scanned again.
			server.runCommand("setblock 0 -58 12 chest");
			choose(context, Feature.CHESTS);
			settle(context);
			check(regions(context) > 0, "added chest found");
			server.runCommand("tp @a 5000 -38 5000");
			context.waitTicks(40);
			game.getClientWorld().waitForChunksDownload();
			settle(context);
			check(regions(context) == 0, "unloaded chunks are forgotten");
			server.runCommand("tp @a 14 -38 -6 35 38");
			context.waitTicks(40);
			game.getClientWorld().waitForChunksDownload();
			settle(context);
			check(regions(context) > 0, "reloaded chunks are scanned");
			choose(context, Feature.CHESTS);

			freecam(context, game);

			for (String language : new String[] {"en_us", "fr_fr"}) {
				var reload = context.computeOnClient(client -> {
					client.getLanguageManager().setSelected(language);
					client.options.languageCode = language;
					return client.reloadResourcePacks();
				});
				context.waitFor(client -> reload.isDone() && client.getOverlay() == null, 600);
			}

			openMenu(context);
			aim(context, Feature.XRAY);
			context.takeScreenshot("8-menu-fr");
			context.getInput().releaseKey(UmbraClient.MENU);
			context.waitTicks(5);
			context.setScreen(() -> new KeyBindsScreen(null, Minecraft.getInstance().options));
			context.waitTicks(3);
			context.runOnClient(client -> client.screen.mouseScrolled(client.screen.width / 2.0, client.screen.height / 2.0, 0, -1000));
			context.waitTicks(3);
			context.takeScreenshot("9-keys-fr");
			context.setScreen(() -> null);
			choose(context, Feature.XRAY);
		}
	}

	private static void freecam(ClientGameTestContext context, TestSingleplayerContext game) {
		var server = game.getServer();
		server.runCommand("gamemode creative @a");
		server.runCommand("setblock 30 -59 3 stone");
		server.runCommand("tp @a 30.5 -60 0.5 0 0");
		context.waitTicks(20);
		Vec3 player = context.<Vec3, RuntimeException>computeOnClient(client -> client.player.position());
		Vec3 onServer = server.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().position());

		choose(context, Feature.FREECAM);
		context.getInput().holdKey(options -> options.keyDown);
		context.getInput().holdKey(options -> options.keyJump);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyDown);
		context.getInput().releaseKey(options -> options.keyJump);
		// The game ignores the first move after a menu closes.
		for (int i = 0; i < 4; i++) {
			context.getInput().moveCursor(0, 80);
			context.waitTicks(2);
		}

		check(context.<Boolean, RuntimeException>computeOnClient(client -> client.gameRenderer.getMainCamera().xRot() > 10), "mouse turns the camera");
		context.takeScreenshot("7-freecam");
		double moved = context.<Double, RuntimeException>computeOnClient(client -> client.gameRenderer.getMainCamera().position().distanceTo(client.player.getEyePosition()));
		check(moved > 4, "freecam moved by " + moved);
		check(context.<Boolean, RuntimeException>computeOnClient(client -> client.player.position().equals(player) && client.player.getXRot() == 0), "player did not move or turn");
		check(server.<Vec3, RuntimeException>computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().position()).equals(onServer), "server sees no move");
		context.getInput().pressMouse(0);
		context.waitTicks(5);
		check(!isAir(context, new BlockPos(30, -59, 3)), "clicks ignored in freecam");

		choose(context, Feature.FREECAM);
		context.waitTicks(2);
		check(context.<Boolean, RuntimeException>computeOnClient(client -> client.gameRenderer.getMainCamera().position().distanceTo(client.player.getEyePosition()) < 0.1), "camera is back");
		context.getInput().pressMouse(0);
		context.waitTicks(5);
		check(isAir(context, new BlockPos(30, -59, 3)), "clicks work again");

		choose(context, Feature.FREECAM);
		server.runCommand("kill @a");
		context.waitTicks(10);
		check(!enabled(context, Feature.FREECAM), "freecam stops on death");
		context.runOnClient(client -> client.player.respawn());
		context.waitTicks(20);
		context.setScreen(() -> null);
	}

	private static void naturalDeepDark(ClientGameTestContext context) {
		context.runOnClient(client -> client.options.renderDistance().set(12));

		try (TestSingleplayerContext game = context.worldBuilder().adjustSettings(creator -> {
			creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(creator.getSettings().worldgenLoadContext()
					.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
			creator.setGenerateStructures(true);
		}).create()) {
			var server = game.getServer();
			server.runCommand("gamemode spectator @a");
			// Deep dark next to this place with seed 1.
			server.runCommand("tp @a -1440 110 864 0 40");
			context.waitTicks(40);
			waitForMostChunks(context);
			context.runOnClient(client -> LOGGER.info("FPS before: {}", client.getFps()));

			measure(context, Feature.SCULK);
			choose(context, Feature.SCULK_BLOCKS);
			measure(context, Feature.CHESTS);
			measure(context, Feature.CAVES);
			context.waitTicks(20);
			context.takeScreenshot("1-all-from-surface");
			context.runOnClient(client -> LOGGER.info("FPS with caves, sculk and chests: {}", client.getFps()));
			choose(context, Feature.SCULK);
			choose(context, Feature.SCULK_BLOCKS);
			choose(context, Feature.CHESTS);
			context.waitTicks(20);
			context.takeScreenshot("2-caves-from-surface");
			server.runCommand("tp @a -1440 -20 864 0 35");
			context.waitTicks(40);
			settle(context);
			context.takeScreenshot("3-caves-underground");
			choose(context, Feature.CAVES);

			choose(context, Feature.XRAY);
			context.waitTicks(100);
			context.takeScreenshot("4-xray");
			context.runOnClient(client -> LOGGER.info("FPS with X-Ray: {}", client.getFps()));
			choose(context, Feature.XRAY);
			context.waitTicks(80);
			context.takeScreenshot("5-xray-off");
			choose(context, Feature.CAVES);
		}

		// Leaving the world with a highlight on must not break the title screen or the next world.
		context.waitTicks(20);
		context.runOnClient(client -> check(HighlightRenderer.regionCount() == 0, "nothing left after leaving the world"));
	}

	private static void measure(ClientGameTestContext context, Feature feature) {
		context.runOnClient(client -> HighlightTracker.INSTANCE.takeMaxTickNanos());
		long start = System.nanoTime();
		choose(context, feature);
		settle(context);
		LOGGER.info("{}: {} chunks in {} ms, longest tick {} us, {} regions", feature,
				context.<Integer, RuntimeException>computeOnClient(client -> client.level.getChunkSource().getLoadedChunksCount()),
				(System.nanoTime() - start) / 1_000_000, HighlightTracker.INSTANCE.takeMaxTickNanos() / 1000, regions(context));
		check(regions(context) > 0, feature + " found in a natural world");
	}

	private static void openMenu(ClientGameTestContext context) {
		context.getInput().holdKey(UmbraClient.MENU);
		context.waitForScreen(RadialMenuScreen.class);
		context.waitTick();
	}

	/** Opens the right page, then moves the real cursor towards the entry. */
	private static void aim(ClientGameTestContext context, Feature feature) {
		// Back to the first page.
		aim(context, 0, 1, 0);
		context.getInput().pressMouse(0);
		context.waitTick();

		for (Category category : Category.values()) {
			int index = category.features().indexOf(feature);

			if (index >= 0) {
				aim(context, category.ordinal(), Category.values().length + 1, 100);
				context.getInput().pressMouse(0);
				context.waitTick();
				aim(context, 0, 1, 0);
				aim(context, index, category.features().size(), 100);
				return;
			}
		}

		aim(context, Category.values().length, Category.values().length + 1, 100);
	}

	private static void aim(ClientGameTestContext context, int index, int count, double radius) {
		double angle = 2 * Math.PI * index / count;
		double[] size = context.computeOnClient(client -> new double[] {client.getWindow().getScreenWidth(), client.getWindow().getScreenHeight()});
		context.getInput().setCursorPos(size[0] / 2 + Math.sin(angle) * radius, size[1] / 2 - Math.cos(angle) * radius);
		context.waitTick();
	}

	private static void choose(ClientGameTestContext context, Feature feature) {
		boolean before = enabled(context, feature);
		openMenu(context);
		aim(context, feature);
		context.getInput().releaseKey(UmbraClient.MENU);
		context.waitTicks(2);
		check(enabled(context, feature) != before, feature + " -> " + !before);
	}

	private static boolean enabled(ClientGameTestContext context, Feature feature) {
		return context.<Boolean, RuntimeException>computeOnClient(client -> feature.enabled());
	}

	private static int enabledCount(ClientGameTestContext context) {
		return context.<Integer, RuntimeException>computeOnClient(client -> (int) Arrays.stream(Feature.values()).filter(feature -> feature != Feature.NAMES && feature.enabled()).count());
	}

	private static boolean isAir(ClientGameTestContext context, BlockPos pos) {
		return context.<Boolean, RuntimeException>computeOnClient(client -> client.level.getBlockState(pos).isAir());
	}

	/** Generating a real world is slow: stop as soon as chunks stop arriving, or after 30 seconds. */
	private static void waitForMostChunks(ClientGameTestContext context) {
		long deadline = System.nanoTime() + 30_000_000_000L;
		int previous = -1;

		while (System.nanoTime() < deadline) {
			int count = context.<Integer, RuntimeException>computeOnClient(client -> client.level.getChunkSource().getLoadedChunksCount());

			if (count == previous && count > 500) {
				return;
			}

			previous = count;
			context.waitTicks(40);
		}
	}

	private static void settle(ClientGameTestContext context) {
		context.waitTicks(2);
		context.waitFor(client -> HighlightTracker.INSTANCE.isIdle() && !HighlightRenderer.uploadsPending(), 600);
		context.waitTicks(2);
	}

	private static int regions(ClientGameTestContext context) {
		return context.<Integer, RuntimeException>computeOnClient(client -> HighlightRenderer.regionCount());
	}

	private static void check(boolean condition, String what) {
		if (!condition) {
			throw new AssertionError("Failed: " + what);
		}

		LOGGER.info("OK: {}", what);
	}
}
