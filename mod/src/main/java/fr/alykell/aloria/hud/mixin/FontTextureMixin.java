package fr.alykell.aloria.hud.mixin;

import fr.alykell.aloria.hud.SmoothTexture;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
//#if MC < 12111
//$$ import org.spongepowered.asm.mixin.Unique;
//#endif

/**
 * Lettres des polices d'Aloria lissées : elles sont préparées quatre fois plus grandes que leur taille, et le jeu les réduit
 * sans filtrage (traits hachés en interface 2 et 3). Seulement les lettres TTF : les caractères en pixels du jeu
 * (images en couleur) restent nets.
 */
@Mixin(FontTexture.class)
public abstract class FontTextureMixin extends AbstractTexture implements SmoothTexture {
	@Shadow
	@Final
	private boolean colored;
	//#if MC < 12111
	//$$ @Unique
	//$$ private boolean aloria$soft;
	//#endif

	@Override
	public void aloria$smooth() {
		if (colored) return;
		//#if MC >= 12111
		SmoothTexture.VIEWS.add(textureView);
		//#else
		//$$ aloria$soft = true;
		//$$ setFilter(true, false);
		//#endif
	}

	//#if MC < 12111
	//$$ /** Le jeu remet le filtrage à chaque texte dessiné */
	//$$ @Override
	//$$ public void setFilter(boolean blur, boolean mipmap) {
	//$$ 	super.setFilter(blur || aloria$soft, mipmap);
	//$$ }
	//#if MC >= 12102
	//#if MC < 12105
	//$$
	//$$ @Override
	//$$ public void setFilter(net.minecraft.util.TriState blur, boolean mipmap) {
	//$$ 	super.setFilter(aloria$soft ? net.minecraft.util.TriState.TRUE : blur, mipmap);
	//$$ }
	//#endif
	//#endif
	//#endif
}
