package fr.alykell.lghud;

import fr.alykell.aloria.hud.module.EffectsModule;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

	@Override
	public void onInitializeClient() {
		try {
			EffectsModule.addSource(Boosters::active);
		} catch (LinkageError e) {
			// Aloria HUD d'avant cette fonction (launcher pas à jour) : le jeu démarre quand même, sans les boosters
			LOGGER.error("Aloria HUD est trop ancien pour afficher les boosters : mettre à jour le launcher Aloria");
		}
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Boosters.tick(mc);
			Egg.tick(mc);
			Pets.tick(mc);
			PackItems.tick(mc);
			OptionsScreen.tick(mc);
			Spy.tick(mc);
		});
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				Boosters.message(message.getString());
				Egg.message(message.getString());
				Pets.message(message.getString());
			}
			Spy.message(message, overlay);
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) Spy.clicked(player.getItemInHand(hand), hit.getBlockPos());
			return InteractionResult.PASS;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(Spy::stop));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("lgespion").executes(command -> {
				command.getSource().sendFeedback(Component.literal(Spy.toggle()));
				return 1;
			})
		));
	}
}
