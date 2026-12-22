package fr.alykell.lghud.espion.mixin;

import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerTabOverlay.class)
public interface TabAccessor {
	@Accessor("header")
	Component lghud$header();

	@Accessor("footer")
	Component lghud$footer();
}
