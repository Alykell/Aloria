package fr.alykell.aloria.hud;

/** Couleurs d'Aloria (ARGB), les mêmes que le launcher, en version nuit pour le jeu. */
public final class Theme {
	public static final int SEA_DEEP = 0xFF0B5F86;
	public static final int SEA = 0xFF1A9BC7;
	public static final int LAGOON = 0xFF5CC8E0;
	public static final int FOAM = 0xFFE8F6FB;
	public static final int SAND = 0xFFF6EAD2;
	public static final int WHITE = 0xFFFFFFFF;
	public static final int TEXT_SOFT = 0xFF8FB3C4;
	public static final int CORAL = 0xFFE5534B;

	/** Fond des fenêtres, cartes et bordures */
	public static final int WINDOW = 0xB4091C27;
	public static final int CARD = 0xA00F2A39;
	public static final int CARD_HOVER = 0xC0143649;
	public static final int CARD_OFF = 0x800C2230;
	public static final int BORDER = 0x305CC8E0;
	public static final int BORDER_HOVER = 0x905CC8E0;


	/** Interface des menus (pas les modules) : neutres bleu nuit, bleu Aloria pour les actions, une couleur par catégorie (icônes et titres de groupe) */
	public static final int UI_SIDE = 0xE0040E1A;
	public static final int UI_PANEL = 0xE60A1C2C;
	public static final int UI_CARD = 0xFF10263A;
	public static final int UI_CARD_HOVER = 0xFF123A53;
	public static final int UI_INSET = 0xFF081827;
	public static final int UI_LINE = 0x405CC8E0;
	public static final int UI_TEXT = 0xFFE3F2F8;
	public static final int UI_MUTED = 0xFF93B6C6;
	public static final int UI_DIM = 0xFF93B6C6;
	public static final int UI_TRACK = 0xFF34505F;
	public static final int UI_ACCENT = 0xFF1A9BC7;
	/** Bas du dégradé de la barre latérale */
	public static final int UI_SIDE_END = 0xD60A283E;
	/** Cartes posées sur la plage, et le creux de leur aperçu */
	public static final int UI_TILE = 0xA80A1C2C;
	public static final int UI_HOLLOW = 0x42000000;
	/** Contour au survol */
	public static final int UI_LINE_HOVER = 0xCC5CC8E0;
	/** Titres de page et liens */
	public static final int UI_TITLE = 0xFF8FDCF0;
	public static final int CAT_INFO = 0xFF5CC8E0;
	public static final int CAT_PVP = 0xFFFF8A80;
	public static final int CAT_RENDER = 0xFFC3A6FF;
	public static final int CAT_GAME = 0xFFFFB86B;
	public static final int CAT_PACKS = 0xFF7BE495;
	public static final int CAT_ALL = 0xFFE3F2F8;

	/** Couleur mélangée : t = 0 donne a, t = 1 donne b (opacité comprise) */
	public static int mix(int a, int b, float t) {
		int r = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int ca = (a >>> shift) & 0xFF;
			int cb = (b >>> shift) & 0xFF;
			r |= Math.round(ca + (cb - ca) * t) << shift;
		}
		return r;
	}


	/** Couleurs proposées pour le texte des modules */
	public static final int[] PALETTE = {
		0xFF5CC8E0, 0xFFFFFFFF, 0xFFF6EAD2, 0xFFFFD166, 0xFF7BE495, 0xFFFF9EC7, 0xFFC3A6FF, 0xFFFF6B6B
	};

	private Theme() {
	}

	public static int withAlpha(int color, int alpha) {
		return (alpha << 24) | (color & 0xFFFFFF);
	}
}
