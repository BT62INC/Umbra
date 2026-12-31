package umbra.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

/** Asks GitHub once per game launch whether a newer release exists. Only tells the player: nothing is downloaded. */
final class UpdateChecker {
	private static final Logger LOGGER = LoggerFactory.getLogger(UmbraClient.MOD_ID);
	private static final URI LATEST_RELEASE = URI.create("https://api.github.com/repos/BT62INC/Umbra/releases/latest");
	private static final URI DOWNLOAD_PAGE = URI.create("https://github.com/BT62INC/Umbra/releases/latest");

	/** Completes with the newer version, or with null when there is none or the check failed. */
	private static @Nullable CompletableFuture<@Nullable String> check;
	private static boolean announced;

	private UpdateChecker() {
	}

	static void start() {
		check = CompletableFuture.supplyAsync(UpdateChecker::findNewerVersion);
	}

	/** Waits for the player to be in a world, where the message can be seen. */
	static void tick(Minecraft client) {
		if (announced || check == null || !check.isDone() || client.player == null || client.screen != null) {
			return;
		}

		announced = true;
		String version = check.getNow(null);

		if (version != null) {
			client.getToastManager().addToast(new UmbraToast(UpdateChecker.class, Component.translatable("toast.umbra.update"), 0xFFFFFF55,
					Component.literal("Umbra " + version), new ItemStack(Items.NETHER_STAR), 6000));
			client.player.displayClientMessage(Component.translatable("message.umbra.update", version,
					Component.translatable("message.umbra.update.link").withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
							.withClickEvent(new ClickEvent.OpenUrl(DOWNLOAD_PAGE)))), false);
		}
	}

	private static @Nullable String findNewerVersion() {
		try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
			HttpRequest request = HttpRequest.newBuilder(LATEST_RELEASE).timeout(Duration.ofSeconds(10))
					.header("Accept", "application/vnd.github+json").header("User-Agent", "Umbra-mod").build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

			if (response.statusCode() != 200) {
				LOGGER.info("Update check: GitHub answered {}", response.statusCode());
				return null;
			}

			String tag = JsonParser.parseString(response.body()).getAsJsonObject().get("tag_name").getAsString();
			Version latest = Version.parse(tag.startsWith("v") ? tag.substring(1) : tag);
			Version current = FabricLoader.getInstance().getModContainer(UmbraClient.MOD_ID).orElseThrow().getMetadata().getVersion();
			return latest.compareTo(current) > 0 ? latest.getFriendlyString() : null;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		} catch (IOException | VersionParsingException | RuntimeException e) {
			LOGGER.info("Update check failed: {}", e.toString());
			return null;
		}
	}
}
