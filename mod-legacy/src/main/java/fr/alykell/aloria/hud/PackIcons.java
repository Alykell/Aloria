package fr.alykell.aloria.hud;

import net.minecraft.util.Identifier;

/**
 * Images de la page « Packs de ressources » (1.8.9 : seulement les packs d'Aloria), composées des textures du jeu
 * et barrées par le bloc barrière (feu à plat, cube de pierre, cristal de l'End), comme dans le mod moderne.
 */
public final class PackIcons {
	private static final Identifier FIRE = new Identifier("minecraft", "textures/blocks/fire_layer_0.png");
	private static final Identifier BARRIER = new Identifier("minecraft", "textures/items/barrier.png");
	private static final Identifier STONE = new Identifier("minecraft", "textures/blocks/stone.png");
	private static final Identifier CRYSTAL = new Identifier("minecraft", "textures/entity/endercrystal/endercrystal.png");

	private PackIcons() {
	}

	/** Dessine l'image du pack dans un carré ; false si le pack n'en a pas */
	public static boolean draw(G g, ModrinthPack pack, int x, int y, int size) {
		if (pack.id.equals("lowFire")) {
			// Première image de l'animation du feu (bande verticale de 32 images)
			flat(g, FIRE, x, y, size, 0, 0, 1, 1 / 32f);
		} else if (pack.id.equals("noRotation")) {
			cube(g, STONE, 1, 1, x + size / 2f, y + 1, size * 0.48f, size * 0.48f,
				new float[] {0, 0, 1, 1}, new float[] {0, 0, 1, 1}, new float[] {0, 0, 1, 1});
		} else if (pack.id.equals("noExplosion")) {
			crystal(g, x, y, size);
		} else return false;
		barrier(g, x, y, size);
		return true;
	}

	private static void barrier(G g, int x, int y, int size) {
		Gfx.above(g, 1, () -> flat(g, BARRIER, x + size * 0.15f, y + size * 0.15f, size * 0.7f, 0, 0, 1, 1));
	}

	private static void flat(G g, Identifier texture, float x, float y, float size, float u0, float v0, float u1, float v1) {
		int c = Gfx.fade(0xFFFFFFFF);
		Gfx.texture(g, texture, new float[] {x, y, x + size, y + size, u0, v0, u1, v1}, new int[] {c, c, c, c});
	}

	/** Cristal de l'End vu de biais : socle de bedrock, cube intérieur, verre par-dessus (texture 64 × 32) */
	private static void crystal(G g, int x, int y, int size) {
		float k = size / 24f;
		float cx = x + size / 2f;
		// Socle 12 × 4 × 12 en (0, 16)
		cube(g, CRYSTAL, 64, 32, cx, y + 13.5f * k, 10.5f * k, 3 * k, new float[] {12, 16, 24, 28}, new float[] {12, 28, 24, 32}, new float[] {24, 28, 36, 32});
		// Cube 8 × 8 × 8 en (32, 0), puis le verre en (0, 0)
		cube(g, CRYSTAL, 64, 32, cx, y + 3.5f * k, 4.5f * k, 4.5f * k, new float[] {40, 0, 48, 8}, new float[] {40, 8, 48, 16}, new float[] {48, 8, 56, 16});
		cube(g, CRYSTAL, 64, 32, cx, y + 0.5f * k, 7 * k, 7 * k, new float[] {8, 0, 16, 8}, new float[] {8, 8, 16, 16}, new float[] {16, 8, 24, 16});
	}

	/**
	 * Pavé vu de biais (dessus, face gauche, face droite) : sommet du dessus en (cx, top), côté a, hauteur h.
	 * Faces : {u0, v0, u1, v1} en pixels d'une texture de texW × texH.
	 */
	private static void cube(G g, Identifier texture, float texW, float texH, float cx, float top, float a, float h,
		float[] up, float[] left, float[] right) {
		float dx = a * 0.866f;
		float dy = a / 2f;
		float[] t = {cx, top};
		float[] l = {cx - dx, top + dy};
		float[] r = {cx + dx, top + dy};
		float[] b = {cx, top + 2 * dy};
		float[] quads = new float[48];
		int[] colors = new int[12];
		face(quads, colors, 0, l, b, r, t, up, texW, texH, 0xFFFFFFFF);
		face(quads, colors, 1, l, new float[] {l[0], l[1] + h}, new float[] {b[0], b[1] + h}, b, left, texW, texH, 0xFFC8C8C8);
		face(quads, colors, 2, b, new float[] {b[0], b[1] + h}, new float[] {r[0], r[1] + h}, r, right, texW, texH, 0xFF9A9A9A);
		Gfx.polygons(g, texture, quads, colors);
	}

	/** Coins haut gauche, bas gauche, bas droite, haut droite de la texture */
	private static void face(float[] quads, int[] colors, int n, float[] tl, float[] bl, float[] br, float[] tr, float[] uv,
		float texW, float texH, int shade) {
		float[][] corners = {tl, bl, br, tr};
		float[][] uvs = {{uv[0], uv[1]}, {uv[0], uv[3]}, {uv[2], uv[3]}, {uv[2], uv[1]}};
		int c = Gfx.fade(shade);
		for (int k = 0; k < 4; k++) {
			int i = (n * 4 + k) * 4;
			quads[i] = corners[k][0];
			quads[i + 1] = corners[k][1];
			quads[i + 2] = uvs[k][0] / texW;
			quads[i + 3] = uvs[k][1] / texH;
			colors[n * 4 + k] = c;
		}
	}
}
