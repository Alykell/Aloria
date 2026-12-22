package fr.alykell.aloria.hud.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;
import java.util.UUID;

/** Barres de boss affichées, et leur dessin par le jeu : aperçu de l'élément « Barres de boss » */
@Mixin(BossHealthOverlay.class)
public interface BossOverlayAccessor {
	@Accessor("events")
	Map<UUID, LerpingBossEvent> aloria$events();

	//#if MC >= 260000
	@Invoker("extractBar")
	//#else
	//$$ @Invoker("drawBar")
	//#endif
	void aloria$drawBar(GuiGraphicsExtractor g, int x, int y, BossEvent event);
}
