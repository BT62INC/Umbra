package umbra.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;

/** Language of the texts of this mod, when it is not the one of the game. Names of items, blocks and mobs belong to the game. */
public final class UmbraLanguage {
	/** Follows the game. */
	static final String AUTO = "auto";

	record Choice(String code, String name) {
	}

	static final List<Choice> CHOICES = List.of(new Choice("en_us", "English"), new Choice("fr_fr", "Français"), new Choice("es_es", "Español"),
			new Choice("de_de", "Deutsch"), new Choice("it_it", "Italiano"), new Choice("pt_br", "Português"), new Choice("pl_pl", "Polski"),
			new Choice("ru_ru", "Русский"));

	private static final Logger LOGGER = LoggerFactory.getLogger(UmbraClient.MOD_ID);

	private static String chosen = AUTO;
	private static String loadedCode = "";
	private static Map<String, String> loaded = Map.of();

	private UmbraLanguage() {
	}

	static String chosen() {
		return chosen;
	}

	/** Unknown codes, from a newer version for instance, follow the game. */
	static void choose(String code) {
		chosen = CHOICES.stream().anyMatch(choice -> choice.code().equals(code)) ? code : AUTO;
	}

	/** Text to use instead of the one of the game, or null. */
	public static @Nullable String get(String key) {
		if (!key.contains("umbra.")) {
			return null;
		}

		String code = chosen.equals(AUTO) ? closest(Minecraft.getInstance().getLanguageManager().getSelected()) : chosen;

		if (!code.equals(loadedCode)) {
			loaded = read(code);
			loadedCode = code;
		}

		return loaded.get(key);
	}

	/** Mexican Spanish gets Spanish rather than English, for instance. */
	private static String closest(String gameCode) {
		String language = gameCode.split("_")[0] + "_";

		for (Choice choice : CHOICES) {
			if (choice.code().startsWith(language)) {
				return choice.code();
			}
		}

		return "en_us";
	}

	private static Map<String, String> read(String code) {
		Map<String, String> texts = new HashMap<>();

		try (InputStream file = UmbraLanguage.class.getResourceAsStream("/assets/umbra/lang/" + code + ".json")) {
			if (file != null) {
				Language.loadFromJson(file, texts::put);
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not read language {}: {}", code, e.toString());
		}

		return texts;
	}
}
