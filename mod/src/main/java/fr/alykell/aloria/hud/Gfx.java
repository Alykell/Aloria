package fr.alykell.aloria.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
//#if MC >= 12106
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jspecify.annotations.Nullable;
//#elseif MC >= 12102
//$$ import net.minecraft.client.renderer.RenderType;
//$$ import net.minecraft.util.ARGB;
//#else
//$$ import com.mojang.blaze3d.systems.RenderSystem;
//#endif

/**
 * Dessin 2D qui diffère selon la version : avant 1.21.6 l'interface utilise une matrice 3D (pushPose, translate x y z),
 * et les icônes se dessinent sans « pipeline ». Le reste du code passe par ici.
 */
public final class Gfx {
	private Gfx() {
	}

	public static void push(GuiGraphicsExtractor g) {
		//#if MC >= 12106
		g.pose().pushMatrix();
		//#else
		//$$ g.pose().pushPose();
		//#endif
	}

	public static void pop(GuiGraphicsExtractor g) {
		//#if MC >= 12106
		g.pose().popMatrix();
		//#else
		//$$ g.pose().popPose();
		//#endif
	}

	public static void translate(GuiGraphicsExtractor g, float x, float y) {
		//#if MC >= 12106
		g.pose().translate(x, y);
		//#else
		//$$ g.pose().translate(x, y, 0);
		//#endif
	}

	/** Dessine un élément par-dessus les textes et objets déjà là (avant 1.21.6, ils sont plus près de l'écran que les fonds) */
	public static void above(GuiGraphicsExtractor g, float z, Runnable draw) {
		//#if MC < 12106
		//$$ g.pose().pushPose();
		//$$ g.pose().translate(0, 0, z);
		//#endif
		draw.run();
		//#if MC < 12106
		//$$ g.pose().popPose();
		//#endif
	}

	public static void scale(GuiGraphicsExtractor g, float scale) {
		//#if MC >= 12106
		g.pose().scale(scale, scale);
		//#else
		//$$ g.pose().scale(scale, scale, 1);
		//#endif
	}

	/** Opacité de tout ce qui passe par fade() : fondu d'ouverture des menus */
	public static float opacity = 1;

	/** Couleur atténuée par le fondu en cours */
	public static int fade(int color) {
		return opacity >= 1 ? color : (Math.round((color >>> 24) * opacity) << 24) | (color & 0xFFFFFF);
	}

	/**
	 * Morceaux d'une texture dessinés en une fois, au filtrage de la texture (« blur » de son .mcmeta).
	 * quads : x0, y0, x1, y1, u0, v0, u1, v1 par morceau (u et v de 0 à 1) ;
	 * colors : haut gauche, bas gauche, bas droite, haut droite par morceau.
	 */
	public static void texture(GuiGraphicsExtractor g, Identifier texture, float[] quads, int[] colors) {
		float[] points = new float[quads.length * 2];
		for (int i = 0, p = 0; i < quads.length; i += 8) {
			for (int k = 0; k < 4; k++) {
				points[p++] = quads[i + CORNER_X[k]];
				points[p++] = quads[i + CORNER_Y[k]];
				points[p++] = quads[i + 4 + CORNER_X[k]];
				points[p++] = quads[i + 4 + CORNER_Y[k]];
			}
		}
		polygons(g, texture, points, colors);
	}

	/**
	 * Quadrilatères quelconques (faces d'un cube vu de biais…) : x, y, u, v de chaque coin, dans l'ordre haut gauche,
	 * bas gauche, bas droite, haut droite de la texture ; colors : une couleur par coin.
	 */
	public static void polygons(GuiGraphicsExtractor g, Identifier texture, float[] quads, int[] colors) {
		//#if MC >= 12106
		float x0 = Float.MAX_VALUE;
		float y0 = Float.MAX_VALUE;
		float x1 = -Float.MAX_VALUE;
		float y1 = -Float.MAX_VALUE;
		for (int i = 0; i < quads.length; i += 4) {
			x0 = Math.min(x0, quads[i]);
			y0 = Math.min(y0, quads[i + 1]);
			x1 = Math.max(x1, quads[i]);
			y1 = Math.max(y1, quads[i + 1]);
		}
		int left = (int) Math.floor(x0);
		int top = (int) Math.floor(y0);
		org.joml.Matrix3x2f pose = new org.joml.Matrix3x2f(g.pose());
		ScreenRectangle clip = g.scissorStack.peek();
		ScreenRectangle area = new ScreenRectangle(left, top, (int) Math.ceil(x1) - left, (int) Math.ceil(y1) - top).transformMaxBounds(pose);
		if (clip != null) area = clip.intersection(area);
		if (area == null) return;
		var image = net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(texture);
		//#if MC >= 12111
		TextureSetup setup = TextureSetup.singleTexture(image.getTextureView(), image.getSampler());
		//#else
		//$$ TextureSetup setup = TextureSetup.singleTexture(image.getTextureView());
		//#endif
		//#if MC >= 260000
		g.guiRenderState.addGuiElement(new Quads(pose, setup, quads, colors, clip, area));
		//#else
		//$$ g.guiRenderState.submitGuiElement(new Quads(pose, setup, quads, colors, clip, area));
		//#endif
		//#elseif MC >= 12102
		//$$ org.joml.Matrix4f pose = g.pose().last().pose();
		//$$ g.drawSpecial(buffers -> vertices(buffers.getBuffer(RenderType.guiTextured(texture)), pose, quads, colors));
		//#else
		//$$ org.joml.Matrix4f pose = g.pose().last().pose();
		//$$ RenderSystem.setShaderTexture(0, texture);
		//$$ RenderSystem.enableBlend();
		//$$ RenderSystem.defaultBlendFunc();
		//#if MC >= 12100
		//$$ RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
		//$$ var buffer = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
		//$$ 	com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
		//$$ vertices(buffer, pose, quads, colors);
		//$$ com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buffer.buildOrThrow());
		//#else
		//$$ RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorTexShader);
		//$$ var buffer = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
		//$$ buffer.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX);
		//$$ vertices(buffer, pose, quads, colors);
		//$$ com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buffer.end());
		//#endif
		//$$ RenderSystem.disableBlend();
		//#endif
	}

	/** Coin k (haut gauche, bas gauche, bas droite, haut droite) d'un morceau : rang de x et de y dans quads */
	private static final int[] CORNER_X = {0, 0, 2, 2};
	private static final int[] CORNER_Y = {1, 3, 3, 1};

	//#if MC >= 12106
	private record Quads(org.joml.Matrix3x2f pose, TextureSetup textureSetup, float[] quads, int[] colors,
		@Nullable ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		//#if MC >= 12109
		public void buildVertices(com.mojang.blaze3d.vertex.VertexConsumer out) {
		//#else
		//$$ public void buildVertices(com.mojang.blaze3d.vertex.VertexConsumer out, float z) {
		//#endif
			for (int i = 0, c = 0; i < quads.length; i += 4, c++) {
				//#if MC >= 12109
				out.addVertexWith2DPose(pose, quads[i], quads[i + 1])
				//#else
				//$$ out.addVertexWith2DPose(pose, quads[i], quads[i + 1], z)
				//#endif
					.setUv(quads[i + 2], quads[i + 3]).setColor(colors[c]);
			}
		}
	}
	//#else
	//$$ private static void vertices(com.mojang.blaze3d.vertex.VertexConsumer out, org.joml.Matrix4f pose, float[] quads, int[] colors) {
	//$$ 	for (int i = 0, c = 0; i < quads.length; i += 4, c++) {
	//#if MC >= 12100
	//$$ 		out.addVertex(pose, quads[i], quads[i + 1], 0).setUv(quads[i + 2], quads[i + 3]).setColor(colors[c]);
	//#else
	//$$ 		out.vertex(pose, quads[i], quads[i + 1], 0).color(colors[c]).uv(quads[i + 2], quads[i + 3]).endVertex();
	//#endif
	//$$ 	}
	//$$ }
	//#endif

	//#if MC < 12106
	//$$ /** Avant 1.21.6 : sprite d'un autre atlas (ex. icônes d'effets) */
	//$$ public static void atlasSprite(GuiGraphicsExtractor g, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int x, int y, int w, int h) {
	//#if MC >= 12102
	//$$ 	g.blitSprite(RenderType::guiTextured, sprite, x, y, w, h);
	//#else
	//$$ 	g.blit(x, y, 0, w, h, sprite);
	//#endif
	//$$ }
	//$$
	//#endif
	/** Icône de l'atlas de l'interface (sprite), avec une opacité de 0 à 1 */
	public static void sprite(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int w, int h, float alpha) {
		//#if MC >= 12106
		g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, w, h, alpha);
		//#elseif MC >= 12102
		//$$ g.blitSprite(RenderType::guiTextured, sprite, x, y, w, h, ARGB.white(alpha));
		//#elseif MC >= 12002
		//$$ RenderSystem.setShaderColor(1, 1, 1, alpha);
		//$$ g.blitSprite(sprite, x, y, w, h);
		//$$ RenderSystem.setShaderColor(1, 1, 1, 1);
		//#endif
		// Avant 1.20.2 : pas d'atlas d'interface, les appelants passent par atlasSprite
	}
}
