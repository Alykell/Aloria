package fr.alykell.aloria.hud.mixin;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.SmoothTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les planches de lettres portent le nom de leur police : celles d'Aloria sont lissées dès leur création. */
@Mixin(TextureManager.class)
public abstract class TextureManagerMixin {
	@Inject(method = "register(Lnet/minecraft/resources/Identifier;Lnet/minecraft/client/renderer/texture/AbstractTexture;)V", at = @At("HEAD"))
	private void aloria$smoothFonts(Identifier id, AbstractTexture texture, CallbackInfo ci) {
		if (texture instanceof SmoothTexture font && id.getNamespace().equals(AloriaHud.MOD_ID)) font.aloria$smooth();
	}
}
