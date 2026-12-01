package fr.alykell.aloria.hud.mixin;

import fr.alykell.aloria.hud.KeptServerPacks;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Adresse du serveur telle que le joueur l'a tapée (liste des serveurs, lancement direct, transfert), notée dès le clic :
 * le serveur envoie ses packs avant que le jeu ne la connaisse (voir KeptServerPacks). ModifyVariable plutôt qu'Inject :
 * les autres paramètres de startConnecting changent selon la version.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectTargetMixin {
	@ModifyVariable(method = "startConnecting", at = @At("HEAD"), argsOnly = true)
	private static ServerData aloria$noteServer(ServerData data) {
		KeptServerPacks.connecting(data == null ? null : data.ip);
		return data;
	}
}
