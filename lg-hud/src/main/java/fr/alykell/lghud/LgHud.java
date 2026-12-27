package fr.alykell.lghud;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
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

	private static boolean openScreen;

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
		AloriaLink.connect();
		if (!AloriaLink.active()) {
			BoosterHud.register();
			ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
				ClientCommands.literal("lghud").executes(command -> {
					// Le chat se ferme après la commande : l'écran s'ouvre au tick suivant
					openScreen = true;
					return 1;
				})));
		}
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Boosters.tick(mc);
			Egg.tick(mc);
			Pets.tick(mc);
			PackItems.tick(mc);
			OptionsScreen.tick(mc);
			if (openScreen && mc.player != null) {
				openScreen = false;
				mc.gui.setScreen(new BoosterScreen(null));
			}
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
