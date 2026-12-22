package fr.alykell.aloria.hud.screen;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.Visual;
import fr.alykell.aloria.hud.config.VisualSettings;
import fr.alykell.aloria.hud.config.VisualSettings.HandTransform;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Réglages d'un module de la catégorie Rendu (mains, bouclier, totem, brouillard), ouverts depuis le menu.
 * Petit panneau en haut de l'écran, sans assombrir le jeu, pour voir chaque réglage en direct.
 */
public class VisualScreen extends AloriaScreen {
	private static final String[][] TABS = {
		{"hands", "visual.tab.hands"}, {"shield", "visual.tab.shield"}, {"totem", "visual.tab.totem"}, {"fog", "visual.tab.fog"}
	};
	private static final int PAD = 8;
	private static final int ROW_H = 15;
	private static final int LABEL_W = 80;

	private String tab = "hands";
	/** Onglet Mains : main principale ou secondaire */
	private boolean offHand;

	public VisualScreen(@Nullable Screen parent, String section) {
		super(Component.literal(Tr.tr("visual.title")), parent);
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

	@Override
	protected void background(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		// Rien : le jeu doit rester visible tel quel pour juger des réglages
	}

	/** Place des libellés : le plus long de l'onglet ouvert */
	private int labelW() {
		String[] labels = tab.equals("fog")
			? new String[] {"Overworld", "Nether", "End", Tr.tr("visual.fogWater"), Tr.tr("visual.fogLava"), Tr.tr("visual.fogSnow")}
			: new String[] {Tr.tr("visual.side"), Tr.tr("visual.height"), Tr.tr("visual.depth"), Tr.tr("edit.size")};
		int widest = 0;
		for (String l : labels) widest = Math.max(widest, w(l));
		return Math.max(78, widest + 8);
	}

	/** Haut de la première ligne et nombre de lignes de curseurs */
	private int contentTop() {
		return switch (tab) {
			case "hands" -> 52;
			case "shield", "totem" -> 45;
			default -> 31;
		};
	}

	private int rows() {
		return switch (tab) {
			case "totem" -> 1;
			case "fog" -> 6;
			default -> 4;
		};
	}

	@Override
	protected void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		// Compact et en haut : les mains (en bas) et le centre de l'écran restent visibles
		int w = Math.min(310, width - 16);
		int x = (width - w) / 2;
		int y = 4;
		int h = contentTop() + rows() * ROW_H + (tab.equals("totem") ? 22 : 0) + 4;
		Draw.smooth(g, x, y, w, h, Draw.WINDOW_RADIUS, Theme.UI_PANEL);
		Draw.smoothOutline(g, x, y, w, h, Draw.WINDOW_RADIUS, true, Theme.UI_LINE);

		// En-tête : retour au menu, nom, réinitialiser et fermeture
		int backW = backButton(g, mouseX, mouseY, x + PAD, y + 8, this::onClose);
		title(g, sectionName(tab), x + PAD + backW + 8, y + 12);
		int closeX = x + w - PAD - 16;
		button(g, mouseX, mouseY, closeX, y + 8, 16, 16, "✕", false, () -> minecraft.gui.setScreen(null));
		String reset = Tr.tr("menu.reset");
		int resetW = w(reset) + 16;
		buttonWithId(resetId(), g, mouseX, mouseY, closeX - 6 - resetW, y + 8, resetW, 16, reset, false, this::reset);

		int oy = y + contentTop();
		switch (tab) {
			case "hands" -> drawHands(g, mouseX, mouseY, x, y, oy, w);
			case "shield" -> drawShield(g, mouseX, mouseY, x, y, oy, w);
			case "totem" -> drawTotem(g, mouseX, mouseY, x, y, oy, w);
			default -> drawFog(g, mouseX, mouseY, x, oy, w);
		}
	}

	private String resetId() {
		return switch (tab) {
			case "hands" -> offHand ? "off:reset" : "main:reset";
			case "shield" -> "shield:reset";
			case "totem" -> "totem:reset";
			default -> "fog:reset";
		};
	}

	/** Remet les réglages de l'onglet ouvert (la main choisie pour Mains) */
	private void reset() {
		VisualSettings d = new VisualSettings();
		switch (tab) {
			case "hands" -> {
				if (offHand) v().offHand = new HandTransform();
				else v().mainHand = new HandTransform();
			}
			case "shield" -> v().shield = new HandTransform();
			case "totem" -> v().totemScale = 1f;
			default -> {
				v().fogOverworld = d.fogOverworld;
				v().fogNether = d.fogNether;
				v().fogEnd = d.fogEnd;
				v().fogWater = d.fogWater;
				v().fogLava = d.fogLava;
				v().fogSnow = d.fogSnow;
			}
		}
	}

	// ---------------------------------------------------------------- lignes communes

	/** Ligne « libellé, curseur, valeur » ; la valeur est arrondie au pas donné */
	private void sliderRow(GuiGraphicsExtractor g, int mouseX, int mouseY, String id, String label, int x, int y, int w,
		float value, float min, float max, float step, String display, Consumer<Float> set) {
		text(g, label, x + PAD + 2, y + 2, Theme.UI_TEXT, false);
		int sx = x + PAD + labelW();
		int sw = x + w - 57 - sx;
		slider(g, mouseX, mouseY, id, sx, y, sw, (value - min) / (max - min), t -> {
			float raw = (float) (min + t * (max - min));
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

	/** Les quatre curseurs d'un objet tenu */
	private void transformRows(GuiGraphicsExtractor g, int mouseX, int mouseY, String id, HandTransform t, int x, int y, int w) {
		sliderRow(g, mouseX, mouseY, id + ":side", Tr.tr("visual.side"), x, y, w, t.side, -0.6f, 0.6f, 0.02f, signed(t.side), v -> t.side = v);
		y += ROW_H;
		sliderRow(g, mouseX, mouseY, id + ":height", Tr.tr("visual.height"), x, y, w, t.height, -0.6f, 0.6f, 0.02f, signed(t.height), v -> t.height = v);
		y += ROW_H;
		sliderRow(g, mouseX, mouseY, id + ":depth", Tr.tr("visual.depth"), x, y, w, t.depth, -0.4f, 0.8f, 0.02f, signed(t.depth), v -> t.depth = v);
		y += ROW_H;
		sliderRow(g, mouseX, mouseY, id + ":scale", Tr.tr("edit.size"), x, y, w, t.scale, 0.3f, 1.5f, 0.05f, times(t.scale), v -> t.scale = v);
	}

	/** Explication d'un onglet, en petit sous l'en-tête */
	private void hint(GuiGraphicsExtractor g, String key, int x, int y) {
		small(g, Tr.tr(key), x + PAD + 2, y + 30, Theme.UI_MUTED);
	}

	// ---------------------------------------------------------------- onglets

	private void drawHands(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int oy, int w) {
		// Choix de la main : pilule bleue qui glisse d'un côté à l'autre
		int tx = x + PAD;
		int ty = y + 29;
		int tw = w - PAD * 2;
		Draw.smooth(g, tx, ty, tw, 18, 9, Theme.UI_INSET);
		float slide = animate("hand:slide", offHand);
		int half = tw / 2;
		Draw.smooth(g, tx + 1 + slide * (tw - half), ty + 1, half - 1, 16, 8, accent);
		String main = Tr.tr("visual.mainHand");
		String off = Tr.tr("visual.offHand");
		centered(g, main, tx + half / 2, ty + 5, Theme.mix(ON_ACCENT, Theme.UI_MUTED, slide));
		centered(g, off, tx + half + (tw - half) / 2, ty + 5, Theme.mix(Theme.UI_MUTED, ON_ACCENT, slide));
		onClick("hand:main", tx, ty, half, 18, () -> offHand = false);
		onClick("hand:off", tx + half, ty, tw - half, 18, () -> offHand = true);
		if (offHand) transformRows(g, mouseX, mouseY, "off", v().offHand, x, oy, w);
		else transformRows(g, mouseX, mouseY, "main", v().mainHand, x, oy, w);
	}

	private void drawShield(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int oy, int w) {
		hint(g, "visual.shieldHint", x, y);
		transformRows(g, mouseX, mouseY, "shield", v().shield, x, oy, w);
	}

	private void drawTotem(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int oy, int w) {
		hint(g, "visual.totemHint", x, y);
		float scale = v().totemScale;
		sliderRow(g, mouseX, mouseY, "totem", Tr.tr("edit.size"), x, oy, w, scale, 0.1f, 1f, 0.05f, times(scale), s -> v().totemScale = s);
		String preview = Tr.tr("visual.preview");
		button(g, mouseX, mouseY, x + PAD, oy + ROW_H + 2, w(preview) + 20, 16, preview, true, Visual::previewTotem);
	}

	private void drawFog(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int w) {
		fogRow(g, mouseX, mouseY, "fog:overworld", "Overworld", x, y, w, v().fogOverworld, p -> v().fogOverworld = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:nether", "Nether", x, y, w, v().fogNether, p -> v().fogNether = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:end", "End", x, y, w, v().fogEnd, p -> v().fogEnd = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:water", Tr.tr("visual.fogWater"), x, y, w, v().fogWater, p -> v().fogWater = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:lava", Tr.tr("visual.fogLava"), x, y, w, v().fogLava, p -> v().fogLava = p);
		y += ROW_H;
		fogRow(g, mouseX, mouseY, "fog:snow", Tr.tr("visual.fogSnow"), x, y, w, v().fogSnow, p -> v().fogSnow = p);
	}

	private void fogRow(GuiGraphicsExtractor g, int mouseX, int mouseY, String id, String label, int x, int y, int w, int value, IntConsumer set) {
		String display = value >= 100 ? Tr.tr("visual.normal") : value <= 0 ? Tr.tr("visual.none") : Tr.tr("visual.percent", value);
		sliderRow(g, mouseX, mouseY, id, label, x, y, w, value, 0, 100, 5, display, f -> set.accept(Math.round(f)));
	}

	@Override
	public void removed() {
		AloriaHud.config().save();
	}
}
