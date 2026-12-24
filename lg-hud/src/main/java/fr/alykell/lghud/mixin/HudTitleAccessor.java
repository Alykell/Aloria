package fr.alykell.lghud.mixin;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Titre affiché en grand au milieu de l'écran */
@Mixin(Hud.class)
public interface HudTitleAccessor {
	@Accessor("titleTime")
	int lghud$titleTime();

	@Accessor("title")
	net.minecraft.network.chat.Component lghud$title();

	@Accessor("subtitle")
	net.minecraft.network.chat.Component lghud$subtitle();
}
