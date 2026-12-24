package fr.alykell.lghud;

import fr.alykell.aloria.hud.module.EffectsModule;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Locale;

public class LgHud implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("LG-HUD");

	/** Joueur sur Lostgard : LG-HUD ne fait rien ailleurs (sauf -Dlghud.partout=true, pour les tests) */
	public static boolean onLostgard() {
		if (Boolean.getBoolean("lghud.partout")) return true;
		ServerData server = Minecraft.getInstance().getCurrentServer();
		if (server == null) return false;
		String host = server.ip.toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "").replaceFirst("\\.$", "");
		return host.equals("lostgard.fr") || host.endsWith(".lostgard.fr");
	}

	/** Fichiers du mod, dans le dossier du profil */
	public static Path folder() {
		return FabricLoader.getInstance().getGameDir().resolve("lg-hud");
	}

	@Override
	public void onInitializeClient() {
		try {
			EffectsModule.addSource(Boosters::active);
		} catch (LinkageError e) {
			// Aloria HUD d'avant cette fonction (launcher pas à jour) : le jeu démarre quand même, sans les boosters
			LOGGER.error("Aloria HUD est trop ancien pour afficher les boosters : mettre à jour le launcher Aloria");
		}
		PetsPanel.register();
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Boosters.tick(mc);
			Egg.tick(mc);
			Pets.tick(mc);
			Alerts.tick(mc);
			PackItems.tick(mc);
			OptionsScreen.tick(mc);
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				Boosters.message(message.getString());
				Egg.message(message.getString());
				Pets.message(message.getString());
			}
		});
	}
}
