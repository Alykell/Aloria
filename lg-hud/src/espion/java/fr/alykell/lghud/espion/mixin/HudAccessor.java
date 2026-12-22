package fr.alykell.lghud.espion.mixin;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface HudAccessor {
	@Accessor("title")
	Component lghud$title();

	@Accessor("subtitle")
	Component lghud$subtitle();

	@Accessor("overlayMessageString")
	Component lghud$actionBar();
}
