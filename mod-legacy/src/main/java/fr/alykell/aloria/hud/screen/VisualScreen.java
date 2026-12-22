package fr.alykell.aloria.hud.screen;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.G;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.Visual;
import fr.alykell.aloria.hud.config.VisualSettings;
import fr.alykell.aloria.hud.config.VisualSettings.HandTransform;
import net.minecraft.client.gui.screen.Screen;

import java.util.Locale;

/**
 * Réglages d'un module de la catégorie Rendu en 1.8.9 : main tenue ou brouillard (mêmes réglages que le mod moderne, sans seconde
 * main, bouclier, totem ni neige poudreuse, absents de cette version), ouverts depuis le menu.
 * Petit panneau en haut de l'écran, sans assombrir le jeu, pour voir chaque réglage en direct.
 */
public class VisualScreen extends AloriaScreen {
	private static final String[][] TABS = {{"hands", "visual.tab.hands"}, {"fog", "visual.tab.fog"}};
	private static final int PAD = 8;
	private static final int ROW_H = 15;

	/** Valeur choisie avec un curseur, déjà arrondie au pas */
	private interface FloatSetter {
		void accept(float value);
	}

	private String tab = "hands";

	public VisualScreen(Screen parent, String section) {
		super(parent);
		this.tab = section;
	}

	/** Nom de la partie ouverte (titre du panneau) */
	public static String sectionName(String section) {
		for (String[] t : TABS) {
			if (t[0].equals(section)) return Tr.tr(t[1]);
		}
		return section;
	}

	/** Pour l'auto-test */
	public void openTab(String id) {
		tab = id;
	}

	private VisualSettings v() {
		return Visual.settings();
	}

	private int rows() {
		return tab.equals("hands") ? 4 : 5;
	}

	@Override
	protected void background(G g, int mouseX, int mouseY) {
		// Rien : le jeu doit rester visible tel quel pour juger des réglages
	}

	/** Place des libellés : le plus long de l'onglet ouvert */
	private int labelW() {
		String[] labels = tab.equals("fog")
			? new String[] {"Overworld", "Nether", "End", Tr.tr("visual.fogWater"), Tr.tr("visual.fogLava")}
			: new String[] {Tr.tr("visual.side"), Tr.tr("visual.height"), Tr.tr("visual.depth"), Tr.tr("edit.size")};
		int widest = 0;
		for (String l : labels) widest = Math.max(widest, w(l));
		return Math.max(78, widest + 8);
	}

	/** Haut de la première ligne (pas de choix de main en 1.8.9) */
	private static final int CONTENT_TOP = 31;

	@Override
	protected void draw(G g, int mouseX, int mouseY) {
		// Compact et en haut : la main (en bas) et le centre de l'écran restent visibles
		int w = Math.min(310, width - 16);
		int x = (width - w) / 2;
		int y = 4;
		int h = CONTENT_TOP + rows() * ROW_H + 4;
		Draw.smooth(g, x, y, w, h, Draw.WINDOW_RADIUS, Theme.UI_PANEL);
		Draw.smoothOutline(g, x, y, w, h, Draw.WINDOW_RADIUS, true, Theme.UI_LINE);

		// En-tête : retour au menu, nom, réinitialiser et fermeture
		int backW = backButton(g, mouseX, mouseY, x + PAD, y + 8, this::onClose);
		title(g, sectionName(tab), x + PAD + backW + 8, y + 12);
		int closeX = x + w - PAD - 16;
		button(g, mouseX, mouseY, closeX, y + 8, 16, 16, "✕", false, () -> client.setScreen(null));
		String reset = Tr.tr("menu.reset");
		int resetW = w(reset) + 16;
		buttonWithId(tab.equals("hands") ? "main:reset" : "fog:reset", g, mouseX, mouseY, closeX - 6 - resetW, y + 8, resetW, 16, reset, false, this::reset);

		int oy = y + CONTENT_TOP;
		if (tab.equals("hands")) drawHand(g, mouseX, mouseY, x, oy, w);
		else drawFog(g, mouseX, mouseY, x, oy, w);
	}

	/** Remet les réglages de l'onglet ouvert */
	private void reset() {
		if (tab.equals("hands")) {
			v().mainHand = new HandTransform();
			return;
		}
		VisualSettings d = new VisualSettings();
		v().fogOverworld = d.fogOverworld;
		v().fogNether = d.fogNether;
		v().fogEnd = d.fogEnd;
		v().fogWater = d.fogWater;
		v().fogLava = d.fogLava;
	}

	// ---------------------------------------------------------------- lignes communes

	/** Ligne « libellé, curseur, valeur » ; la valeur est arrondie au pas donné */
	private void sliderRow(G g, int mouseX, int mouseY, String id, String label, int x, int y, int w,
		float value, final float min, final float max, final float step, String display, final FloatSetter set) {
		text(g, label, x + PAD + 2, y + 2, Theme.UI_TEXT, false);
		int sx = x + PAD + labelW();
		int sw = x + w - 57 - sx;
		slider(g, mouseX, mouseY, id, sx, y, sw, (value - min) / (max - min), t -> {
			float raw = min + t * (max - min);
			set.accept(Math.round(raw / step) * step);
		});
		text(g, display, x + w - PAD - 2 - w(display), y + 2, Theme.UI_TITLE, false);
	}

	private static String signed(float value) {
		return value == 0 ? Tr.tr("visual.normal") : String.format(Locale.ROOT, "%+.2f", value);
	}

	private static String times(float value) {
		return value == 1f ? Tr.tr("visual.normal") : String.format(Locale.ROOT, "×%.2f", value);
	}

	// ---------------------------------------------------------------- onglets

	/** La seule main de la 1.8.9 : quatre curseurs */
	private void drawHand(G g, int mouseX, int mouseY, int x, int y, int w) {
		final HandTransform t = v().mainHand;
		sliderRow(g, mouseX, mouseY, "main:side", Tr.tr("visual.side"), x, y, w, t.side, -0.6f, 0.6f, 0.02f, signed(t.side), value -> t.side = value);
		y += ROW_H;
		sliderRow(g, mouseX, mouseY, "main:height", Tr.tr("visual.height"), x, y, w, t.height, -0.6f, 0.6f, 0.02f, signed(t.height), value -> t.height = value);
		y += ROW_H;
		sliderRow(g, mouseX, mouseY, "main:depth", Tr.tr("visual.depth"), x, y, w, t.depth, -0.4f, 0.8f, 0.02f, signed(t.depth), value -> t.depth = value);
		y += ROW_H;
		sliderRow(g, mouseX, mouseY, "main:scale", Tr.tr("edit.size"), x, y, w, t.scale, 0.3f, 1.5f, 0.05f, times(t.scale), value -> t.scale = value);
	}

	private void drawFog(G g, int mouseX, int mouseY, int x, int y, int w) {
		fogRow(g, mouseX, mouseY, "fog:overworld", "Overworld", x, y, w, v().fogOverworld, p -> v().fogOverworld = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:nether", "Nether", x, y, w, v().fogNether, p -> v().fogNether = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:end", "End", x, y, w, v().fogEnd, p -> v().fogEnd = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:water", Tr.tr("visual.fogWater"), x, y, w, v().fogWater, p -> v().fogWater = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:lava", Tr.tr("visual.fogLava"), x, y, w, v().fogLava, p -> v().fogLava = p);
	}

	/** Pourcentage de brouillard choisi */
	private interface PercentSetter {
		void accept(int percent);
	}

	private void fogRow(G g, int mouseX, int mouseY, String id, String label, int x, int y, int w, int value, final PercentSetter set) {
		String display = value >= 100 ? Tr.tr("visual.normal") : value <= 0 ? Tr.tr("visual.none") : Tr.tr("visual.percent", value);
		sliderRow(g, mouseX, mouseY, id, label, x, y, w, value, 0, 100, 5, display, f -> set.accept(Math.round(f)));
	}

	@Override
	public void removed() {
		AloriaHud.config().save();
	}
}
