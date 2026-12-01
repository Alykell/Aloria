package fr.alykell.aloria.hud.mixin;

//#if MC >= 12100
import com.mojang.blaze3d.font.GlyphProvider;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.List;
import net.minecraft.client.gui.font.FontManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fin du chargement de chaque police (fils secondaires) : le jeu demande chaque caractère à toutes les sources, de la
 * dernière à la première, jusqu'à celle qui le connaît ; seul effet : préparer d'avance l'image de ce caractère chez
 * cette source. Avec les milliers de sources d'un pack ItemsAdder, ~20 s (Lostgard, 2026-12-01). Même travail ici en
 * parcourant chaque source une fois, de la dernière à la première, pour les caractères qu'aucune source après elle n'a.
 */
@Mixin(FontManager.class)
public abstract class FontManagerMixin {
	@Inject(method = "finalizeProviderLoading", at = @At("HEAD"), cancellable = true)
	private void aloria$fastFinalize(List<GlyphProvider.Conditional> list, GlyphProvider.Conditional fallback, CallbackInfo ci) {
		ci.cancel();
		list.add(0, fallback);
		IntSet done = new IntOpenHashSet();
		done.add(32); // l'espace : ignoré par le jeu aussi
		for (int i = list.size() - 1; i >= 0; i--) {
			GlyphProvider provider = list.get(i).provider();
			for (IntIterator it = provider.getSupportedGlyphs().iterator(); it.hasNext(); ) {
				int codepoint = it.nextInt();
				if (!done.contains(codepoint) && provider.getGlyph(codepoint) != null) done.add(codepoint);
			}
		}
	}
}
//#else
//$$ import net.minecraft.client.gui.font.FontManager;
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$
//$$ /** Avant 1.21 : autre forme (liste de GlyphProvider), non accélérée. */
//$$ @Mixin(FontManager.class)
//$$ public abstract class FontManagerMixin {}
//#endif
