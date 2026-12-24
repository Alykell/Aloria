package fr.alykell.lghud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Réglages du sous-menu LG-HUD de /options, gardés dans lg-hud/options.json. */
public final class Options {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Options current;

	public boolean boosters = true;
	public boolean egg = true;
	public boolean trips = true;
	public boolean kennel = true;
	/** Temps de la dernière expédition à rentrer (sinon : de la prochaine) */
	public boolean lastTrip = true;
	/** Gros message à l'écran quand c'est fini (Alerts) : au choix du joueur, rien au départ */
	public boolean tripAlert = false;
	public boolean kennelAlert = false;
	public boolean eggAlert = false;
	public boolean alertSound = false;
	/** Hauteur donnée au scoreboard des familiers (part de l'écran) ; une autre valeur dans Aloria HUD = déplacé par le joueur */
	public float scoreboardY = -1;

	public static Options get() {
		if (current == null) {
			try {
				current = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Options.class);
			} catch (IOException | RuntimeException e) {
				// Premier lancement, ou fichier abîmé : réglages d'origine
			}
			if (current == null) current = new Options();
		}
		return current;
	}

	void save() {
		try {
			Files.createDirectories(LgHud.folder());
			Files.writeString(file(), GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LgHud.LOGGER.warn("Réglages : enregistrement impossible", e);
		}
	}

	private static Path file() {
		return LgHud.folder().resolve("options.json");
	}
}
