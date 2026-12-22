package fr.alykell.aloria.hud;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.lwjgl.opengl.GL11;

/**
 * Mêmes noms que la classe Gfx du mod moderne, pour garder le code des menus identique : fondu d'ouverture
 * et formes lisses (morceaux de texture aux coins colorés, dessinés en une fois).
 */
public final class Gfx {
	private Gfx() {
	}

	public static void push(G g) {
		g.push();
	}

	public static void pop(G g) {
		g.pop();
	}

	public static void translate(G g, float x, float y) {
		g.translate(x, y);
	}

	public static void scale(G g, float scale) {
		g.scale(scale);
	}

	/** Par-dessus les objets déjà dessinés (dessinés plus près de l'écran que les fonds) */
	public static void above(G g, float z, Runnable draw) {
		GlStateManager.pushMatrix();
		GlStateManager.translate(0, 0, z);
		draw.run();
		GlStateManager.popMatrix();
	}

	/** Opacité de tout ce qui passe par fade() : fondu d'ouverture des menus */
	public static float opacity = 1;

	/** Couleur atténuée par le fondu en cours */
	public static int fade(int color) {
		return opacity >= 1 ? color : (Math.round((color >>> 24) * opacity) << 24) | (color & 0xFFFFFF);
	}

	/**
	 * Morceaux d'une texture : x0, y0, x1, y1, u0, v0, u1, v1 par morceau (u et v de 0 à 1) ;
	 * colors : haut gauche, bas gauche, bas droite, haut droite par morceau.
	 */
	public static void texture(G g, Identifier texture, float[] quads, int[] colors) {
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

	private static final int[] CORNER_X = {0, 0, 2, 2};
	private static final int[] CORNER_Y = {1, 3, 3, 1};

	/** Quadrilatères quelconques : x, y, u, v de chaque coin (haut gauche, bas gauche, bas droite, haut droite) ; une couleur par coin */
	public static void polygons(G g, Identifier texture, float[] quads, int[] colors) {
		if (quads.length == 0) return;
		UiTexture.ensure(texture);
		MinecraftClient.getInstance().getTextureManager().bindTexture(texture);
		GlStateManager.enableTexture();
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
		// Sans ça, la 1.8.9 jette les pixels presque transparents : les bords lissés seraient coupés
		GlStateManager.disableAlphaTest();
		GlStateManager.shadeModel(GL11.GL_SMOOTH);
		GlStateManager.color(1, 1, 1, 1);
		Tessellator tessellator = Tessellator.getInstance();
		BufferBuilder buffer = tessellator.getBuffer();
		buffer.begin(GL11.GL_QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
		for (int i = 0, c = 0; i < quads.length; i += 4, c++) {
			int color = colors[c];
			buffer.vertex(quads[i], quads[i + 1], 0).texture(quads[i + 2], quads[i + 3])
				.color((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, (color >>> 24) & 0xFF).next();
		}
		tessellator.draw();
		GlStateManager.shadeModel(GL11.GL_FLAT);
		GlStateManager.enableAlphaTest();
	}
}
