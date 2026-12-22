package fr.alykell.aloria.hud;

import fr.alykell.aloria.hud.config.GlobalSettings;
import fr.alykell.aloria.hud.config.ModuleSettings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Formes arrondies. Les rectangles ne se chevauchent pas, pour qu'une couleur semi-transparente
 * reste uniforme (sinon les recouvrements apparaîtraient plus foncés).
 */
public final class Draw {
	private Draw() {
	}

	private static final Identifier UI = Identifier.fromNamespaceAndPath(AloriaHud.MOD_ID, "textures/ui/ui.png");
	private static final Identifier BEACH = Identifier.fromNamespaceAndPath(AloriaHud.MOD_ID, "textures/ui/beach.png");
	/** beach.png : fenêtre de 600 × 310 en 2x, coins de 12 px */
	private static final float BEACH_W = 600;
	private static final float BEACH_H = 310;
	public static final float WINDOW_RADIUS = 12;

	/** Forme lisse (coins en image) : rayon ramené à la moitié du petit côté */
	public static void smooth(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, int color) {
		smooth(g, x, y, w, h, radius, color, color, color, color);
	}

	/** Forme lisse en dégradé : couleurs en haut à gauche, en bas à gauche, en bas à droite, en haut à droite */
	public static void smooth(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, int tl, int bl, int br, int tr) {
		shape(g, UiAtlas.FILL, x, y, w, h, radius, false, tl, bl, br, tr);
	}

	/** Forme dont seuls les coins de gauche sont arrondis (barre latérale) */
	public static void smoothLeft(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, int top, int bottom) {
		shape(g, UiAtlas.FILL, x, y, w, h, radius, true, top, bottom, bottom, top);
	}

	/** Contour lisse, à l'intérieur du rectangle : 0,5 px (fin) ou 1 px */
	public static void smoothOutline(GuiGraphicsExtractor g, float x, float y, float w, float h, float radius, boolean thin, int color) {
		shape(g, thin ? UiAtlas.RING_THIN : UiAtlas.RING, x, y, w, h, radius, false, color, color, color, color);
	}

	/** Halo autour d'un bouton en pilule de 18 px de haut */
	public static void glow(GuiGraphicsExtractor g, float x, float y, float w, float h, int color) {
		float m = UiAtlas.GLOW;
		nine(g, UI, x - m, y - m, w + 2 * m, h + 2 * m, h / 2 + m,
			UiAtlas.GLOW_AT[0], UiAtlas.GLOW_AT[1], (9 + m) * UiAtlas.SCALE, 2 * UiAtlas.SCALE, 2 * UiAtlas.SCALE,
			UiAtlas.SIZE, UiAtlas.SIZE, false, color, color, color, color);
	}

	/** Fond des fenêtres : plage de nuit déjà floutée, aux coins arrondis */
	public static void beach(GuiGraphicsExtractor g, float x, float y, float w, float h) {
		float c = WINDOW_RADIUS;
		nine(g, BEACH, x, y, w, h, c, 0, 0, c, BEACH_W - 2 * c, BEACH_H - 2 * c, BEACH_W, BEACH_H, false,
			0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF);
	}

	/** Rectangle droit, en dégradé (couleurs en haut à gauche, en bas à gauche, en bas à droite, en haut à droite) */
	public static void rect(GuiGraphicsExtractor g, float x, float y, float w, float h, int tl, int bl, int br, int tr) {
		float[] cell = UiAtlas.FILL[UiAtlas.FILL.length - 1];
		float u = (cell[1] + cell[0] * UiAtlas.SCALE + 2) / UiAtlas.SIZE;
		float v = (cell[2] + cell[0] * UiAtlas.SCALE + 2) / UiAtlas.SIZE;
		Gfx.texture(g, UI, new float[] {x, y, x + w, y + h, u, v, u, v}, new int[] {Gfx.fade(tl), Gfx.fade(bl), Gfx.fade(br), Gfx.fade(tr)});
	}

	/**
	 * Bande en dégradé horizontal aux bouts arrondis, dessinée en colonnes d'un pixel : color donne la couleur du haut
	 * et du bas de chaque colonne (t de 0 à 1).
	 */
	public static void roundedStrip(GuiGraphicsExtractor g, float x, float y, int w, float h, float radius,
		java.util.function.Function<Float, int[]> color) {
		for (int i = 0; i < w; i++) {
			float d = Math.min(i + 0.5f, w - i - 0.5f);
			float cut = d >= radius ? 0 : radius - (float) Math.sqrt(radius * radius - (radius - d) * (radius - d));
			int[] c = color.apply(w <= 1 ? 0 : i / (float) (w - 1));
			int top = Theme.mix(c[0], c[1], cut / h);
			int bottom = Theme.mix(c[1], c[0], cut / h);
			rect(g, x + i, y + cut, 1, h - 2 * cut, top, bottom, bottom, top);
		}
	}

	/** Disque plein centré sur (cx, cy) */
	public static void dot(GuiGraphicsExtractor g, float cx, float cy, float diameter, int color) {
		smooth(g, cx - diameter / 2, cy - diameter / 2, diameter, diameter, diameter / 2, color);
	}

	/** Trait horizontal de 0,5 px */
	public static void line(GuiGraphicsExtractor g, float x0, float y, float x1, int color) {
		float[] cell = UiAtlas.FILL[UiAtlas.FILL.length - 1];
		float u = (cell[1] + cell[0] * UiAtlas.SCALE + 2) / UiAtlas.SIZE;
		float v = (cell[2] + cell[0] * UiAtlas.SCALE + 2) / UiAtlas.SIZE;
		int c = Gfx.fade(color);
		Gfx.texture(g, UI, new float[] {x0, y, x1, y + 0.5f, u, v, u, v}, new int[] {c, c, c, c});
	}

	/** Icône centrée sur un point */
	public static void icon(GuiGraphicsExtractor g, UiAtlas.Icon icon, float cx, float cy, int color) {
		float half = icon.side / 2f;
		float size = UiAtlas.SIZE;
		float texels = icon.side * UiAtlas.SCALE;
		int c = Gfx.fade(color);
		Gfx.texture(g, UI, new float[] {cx - half, cy - half, cx + half, cy + half,
			icon.x / size, icon.y / size, (icon.x + texels) / size, (icon.y + texels) / size}, new int[] {c, c, c, c});
	}

	private static void shape(GuiGraphicsExtractor g, float[][] table, float x, float y, float w, float h, float radius, boolean squareRight,
		int tl, int bl, int br, int tr) {
		if (w <= 0 || h <= 0) return;
		float r = Math.min(radius, Math.min(squareRight ? w : w / 2, h / 2));
		float[] cell = table[0];
		for (float[] candidate : table) {
			if (Math.abs(candidate[0] - r) < Math.abs(cell[0] - r)) cell = candidate;
		}
		nine(g, UI, x, y, w, h, r, cell[1], cell[2], cell[0] * UiAtlas.SCALE, 2 * UiAtlas.SCALE, 2 * UiAtlas.SCALE,
			UiAtlas.SIZE, UiAtlas.SIZE, squareRight, tl, bl, br, tr);
	}

	/** Image découpée en neuf : coins de taille fixe, bords et milieu étirés ; u, v, corner, midU et midV dans l'unité de texW et texH */
	private static void nine(GuiGraphicsExtractor g, Identifier texture, float x, float y, float w, float h, float r,
		float u, float v, float corner, float midU, float midV, float texW, float texH, boolean squareRight, int tl, int bl, int br, int tr) {
		float[] xs = {x, x + r, squareRight ? x + w : x + w - r, x + w};
		float[] ys = {y, y + r, y + h - r, y + h};
		float[] us = {u / texW, (u + corner) / texW, (u + corner + midU) / texW, (u + 2 * corner + midU) / texW};
		float[] vs = {v / texH, (v + corner) / texH, (v + corner + midV) / texH, (v + 2 * corner + midV) / texH};
		int columns = squareRight ? 2 : 3;
		int n = 0;
		for (int i = 0; i < columns; i++) for (int j = 0; j < 3; j++) if (xs[i + 1] > xs[i] && ys[j + 1] > ys[j]) n++;
		float[] quads = new float[n * 8];
		int[] colors = new int[n * 4];
		boolean plain = tl == bl && bl == br && br == tr;
		int flat = Gfx.fade(tl);
		int q = 0;
		for (int i = 0; i < columns; i++) {
			for (int j = 0; j < 3; j++) {
				if (xs[i + 1] <= xs[i] || ys[j + 1] <= ys[j]) continue;
				int a = q * 8;
				quads[a] = xs[i];
				quads[a + 1] = ys[j];
				quads[a + 2] = xs[i + 1];
				quads[a + 3] = ys[j + 1];
				quads[a + 4] = us[i];
				quads[a + 5] = vs[j];
				quads[a + 6] = us[i + 1];
				quads[a + 7] = vs[j + 1];
				for (int k = 0; k < 4; k++) {
					float fx = (xs[k < 2 ? i : i + 1] - x) / w;
					float fy = (ys[k == 0 || k == 3 ? j : j + 1] - y) / h;
					colors[q * 4 + k] = plain ? flat : Gfx.fade(Theme.mix(Theme.mix(tl, tr, fx), Theme.mix(bl, br, fx), fy));
				}
				q++;
			}
		}
		Gfx.texture(g, texture, quads, colors);
	}

	/** Rectangle aux coins arrondis (rayon 2 px) */
	public static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		if (w < 4 || h < 4) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		g.fill(x + 2, y, x + w - 2, y + h, color);
		g.fill(x + 1, y + 1, x + 2, y + h - 1, color);
		g.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, color);
		g.fill(x, y + 2, x + 1, y + h - 2, color);
		g.fill(x + w - 1, y + 2, x + w, y + h - 2, color);
	}

	/** Contour arrondi d'un pixel */
	public static void roundOutline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.horizontalLine(x + 2, x + w - 3, y, color);
		g.horizontalLine(x + 2, x + w - 3, y + h - 1, color);
		g.verticalLine(x, y + 2, y + h - 3, color);
		g.verticalLine(x + w - 1, y + 2, y + h - 3, color);
		g.fill(x + 1, y + 1, x + 2, y + 2, color);
		g.fill(x + w - 2, y + 1, x + w - 1, y + 2, color);
		g.fill(x + 1, y + h - 2, x + 2, y + h - 1, color);
		g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color);
	}

	/** Coins des modules du HUD */
	public static final float MODULE_RADIUS = 5;

	/** Fond et bordure d'un module, selon ses réglages (couleur, opacité, épaisseur de bordure), coins lisses */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, ModuleSettings s) {
		if (s.background) smooth(g, x, y, w, h, MODULE_RADIUS, Theme.withAlpha(s.bgColor, Math.round(Mth.clamp(s.opacity, 0, 100) * 2.55f)));
		for (int i = 0; i < s.borderWidth && w - 2 * i >= 4 && h - 2 * i >= 4; i++) {
			smoothOutline(g, x + i, y + i, w - 2 * i, h - 2 * i, Math.max(1.5f, MODULE_RADIUS - i), false, s.borderColor);
		}
	}

	/** Couleur du texte d'un module : la couleur commune si elle est activée, sauf pour un module au style indépendant */
	public static int textColor(ModuleSettings s) {
		GlobalSettings global = AloriaHud.config().global();
		return global.sameTextColor && !s.ownStyle ? global.textColor : s.color;
	}
}
