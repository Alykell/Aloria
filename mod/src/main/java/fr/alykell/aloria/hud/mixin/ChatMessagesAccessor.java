package fr.alykell.aloria.hud.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Messages du chat (le plus récent en premier) : aperçu de l'élément « Chat » */
@Mixin(ChatComponent.class)
public interface ChatMessagesAccessor {
	@Accessor("allMessages")
	List<GuiMessage> aloria$messages();
}
