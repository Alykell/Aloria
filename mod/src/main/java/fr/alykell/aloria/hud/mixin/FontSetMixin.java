package fr.alykell.aloria.hud.mixin;

//#if MC >= 12100
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
//#if MC >= 12111
import com.mojang.blaze3d.font.UnbakedGlyph;
//#endif
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.SpecialGlyphs;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Polices des gros packs de serveur (ItemsAdder, Oraxen…) : des milliers de petites sources d'images (une par icône)
 * placées avant la police de base (~60 000 caractères). Le jeu cherche, pour chaque caractère, la première source qui le
 * dessine en les essayant toutes une par une : des centaines de millions d'essais, ~2 min de blocage au chargement
 * (pack de Lostgard, 2026-12-01). Même résultat ici en parcourant chaque source une seule fois : elle prend les
 * caractères qu'elle dessine et qu'aucune source avant elle n'a déjà pris.
 */
@Mixin(FontSet.class)
public abstract class FontSetMixin {
	@Shadow
	@Final
	private Int2ObjectMap<IntList> glyphsByWidth;

	@Inject(method = "selectProviders", at = @At("HEAD"), cancellable = true)
	private void aloria$fastSelect(List<GlyphProvider.Conditional> providers, Set<FontOption> options, CallbackInfoReturnable<List<GlyphProvider>> cir) {
		List<GlyphProvider> selected = new ArrayList<>();
		for (GlyphProvider.Conditional conditional : providers) {
			if (conditional.filter().apply(options)) selected.add(conditional.provider());
		}
		IntSet taken = new IntOpenHashSet();
		List<GlyphProvider> used = new ArrayList<>();
		for (GlyphProvider provider : selected) {
			boolean any = false;
			for (IntIterator it = provider.getSupportedGlyphs().iterator(); it.hasNext(); ) {
				int codepoint = it.nextInt();
				if (taken.contains(codepoint)) continue;
				//#if MC >= 12111
				UnbakedGlyph glyph = provider.getGlyph(codepoint);
				if (glyph == null) continue;
				GlyphInfo info = glyph.info();
				//#else
				//$$ GlyphInfo info = provider.getGlyph(codepoint);
				//$$ if (info == null) continue;
				//#endif
				taken.add(codepoint);
				any = true;
				if (info != SpecialGlyphs.MISSING) {
					glyphsByWidth.computeIfAbsent(Mth.ceil(info.getAdvance(false)), w -> new IntArrayList()).add(codepoint);
				}
			}
			if (any) used.add(provider);
		}
		cir.setReturnValue(used);
	}
}
//#else
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import net.minecraft.client.gui.font.FontSet;
//$$
//$$ /** Avant 1.21 : le choix des sources de la police est fait autrement (FontSet.reload), non accéléré. */
//$$ @Mixin(FontSet.class)
//$$ public abstract class FontSetMixin {}
//#endif
