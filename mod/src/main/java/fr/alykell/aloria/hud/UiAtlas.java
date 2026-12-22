package fr.alykell.aloria.hud;

/** Place des formes et des icônes dans textures/ui/ui.png. Écrit par scripts/hud-textures.mjs : ne pas modifier à la main. */
public final class UiAtlas {
	static final int SIZE = 512;
	/** Texels par pixel d'interface */
	static final int SCALE = 4;
	/** {rayon, x, y} : carré arrondi de côté 2 × rayon + 2 */
	static final float[][] FILL = {
		{1.5f, 1, 1},
		{2f, 64, 1},
		{3f, 139, 1},
		{4f, 238, 1},
		{4.5f, 361, 1},
		{5f, 1, 46},
		{6f, 148, 46},
		{7f, 319, 46},
		{8f, 66, 111},
		{9f, 285, 111},
		{12f, 82, 192}
	};
	/** Contours de 0,5 px */
	static final float[][] RING_THIN = {
		{1.5f, 22, 1},
		{2f, 89, 1},
		{3f, 172, 1},
		{4f, 279, 1},
		{4.5f, 406, 1},
		{5f, 50, 46},
		{6f, 205, 46},
		{7f, 384, 46},
		{8f, 139, 111},
		{9f, 366, 111},
		{12f, 187, 192}
	};
	/** Contours de 1 px */
	static final float[][] RING = {
		{1.5f, 43, 1},
		{2f, 114, 1},
		{3f, 205, 1},
		{4f, 320, 1},
		{4.5f, 451, 1},
		{5f, 99, 46},
		{6f, 262, 46},
		{7f, 1, 111},
		{8f, 212, 111},
		{9f, 1, 192},
		{12f, 292, 192}
	};
	/** Halo d'une pilule de rayon 9, qui déborde de GLOW px */
	static final int GLOW = 6;
	static final int[] GLOW_AT = {1, 297};

	private UiAtlas() {
	}

	/** Icônes : côté de la case (pixels d'interface), x, y */
	public enum Icon {
		LOGO(16, 130, 297),
		ALL(10, 195, 297),
		INFO(10, 236, 297),
		PVP(10, 277, 297),
		RENDER(10, 318, 297),
		GAME(10, 359, 297),
		PACKS(10, 400, 297),
		GENERAL(10, 441, 297),
		SEARCH(10, 1, 426),
		CLOSE(10, 42, 426),
		BACK(10, 83, 426),
		PREVIOUS(10, 124, 426),
		NEXT(10, 165, 426),
		MINUS(10, 206, 426),
		PLUS(10, 247, 426),
		MOVE(10, 288, 426),
		CHECK(10, 329, 426);

		final int side;
		final int x;
		final int y;

		Icon(int side, int x, int y) {
			this.side = side;
			this.x = x;
			this.y = y;
		}
	}
}
