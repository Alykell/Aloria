package fr.alykell.aloria.hud.mixin;

//#if MC >= 12111
import com.mojang.renderpearl.api.textures.FilterMode;
import fr.alykell.aloria.hud.SmoothTexture;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.state.gui.GlyphRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Lettres des polices d'Aloria lissées dans l'interface (voir FontTextureMixin). */
@Mixin(GlyphRenderState.class)
public abstract class GlyphFilterMixin {
	@Shadow
	@Final
	private TextRenderable renderable;

	@ModifyArg(method = "textureSetup", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/systems/SamplerCache;getClampToEdge(Lcom/mojang/renderpearl/api/textures/FilterMode;)Lcom/mojang/renderpearl/api/textures/GpuSampler;"))
	private FilterMode aloria$smooth(FilterMode filter) {
		return SmoothTexture.VIEWS.contains(renderable.textureView()) ? FilterMode.LINEAR : filter;
	}
}
//#else
//$$ import net.minecraft.client.gui.font.FontTexture;
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$
//$$ /** Avant 1.21.11 : le filtre est celui de la texture, réglé par FontTextureMixin. */
//$$ @Mixin(FontTexture.class)
//$$ public abstract class GlyphFilterMixin {}
//#endif
