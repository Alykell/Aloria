package fr.alykell.lghud;

import fr.alykell.lghud.Boosters.Active;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Boosters à l'écran, présentés comme le module Effets d'Aloria HUD : icône, nom et bonus, temps restant.
 * Dessiné par LG-HUD lui-même : il marche sans Aloria HUD (Lunar, autre launcher…). Place et style : BoosterScreen.
 */
public final class BoosterHud {
	/** Écart minimal avec le bord de l'écran */
	static final int MARGIN = 3;
	private static final int PAD = 4;
	private static final int GAP = 4;
	private static final int ICON = 18;
	private static final int ROW = 22;
	private static final int RADIUS = 5;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int BACKGROUND = 0xA60A1C2C;
	private static final int BORDER = 0x4D5CC8E0;
	/** Couleurs proposées pour les noms : lagon (celle d'Aloria), blanc, jaune, vert, orange, rose, violet */
	static final int[] COLORS = {0xFF5CC8E0, WHITE, 0xFFFFF176, 0xFFB6F09C, 0xFFFFAE57, 0xFFFF9EC4, 0xFFC9A7FF};
	private static final Style NUNITO = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("lghud", "nunito")));
	private static boolean failed;

	/** Rectangle occupé à l'écran, taille comprise */
	public record Bounds(int x, int y, int width, int height) {
		boolean contains(double px, double py) {
			return px >= x && px < x + width && py >= y && py < y + height;
		}
	}

	private BoosterHud() {
	}

	static void register() {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("lghud", "boosters"), (g, delta) -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.gui.hud.isHidden() || mc.gui.screen() instanceof BoosterScreen) return;
			try {
				List<Active> rows = Boosters.active();
				if (!rows.isEmpty()) draw(g, rows, bounds(rows, g.guiWidth(), g.guiHeight()));
			} catch (RuntimeException e) {
				// Le dessin a lieu à chaque image : signalé une fois, et le jeu continue
				if (!failed) LgHud.LOGGER.error("Boosters : erreur d'affichage, ignorée", e);
				failed = true;
			}
		});
	}

	/** Exemple montré dans l'écran de placement quand aucun booster n'est actif */
	static List<Active> example() {
		return List.of(new Active(new ItemStack(Items.HONEY_BOTTLE), "Booster Mineur", "+14.35%", 1137),
			new Active(new ItemStack(Items.BEETROOT_SOUP), "Salade de feunuf", "+1 XP", 254));
	}

	private static Component text(String text) {
		return Component.literal(text).withStyle(Options.get().boosterNunito ? NUNITO : Style.EMPTY);
	}

	private static int width(String text) {
		return Minecraft.getInstance().font.width(text(text));
	}

	private static int fullWidth(List<Active> rows) {
		int width = 0;
		for (Active row : rows) {
			int name = width(row.name()) + (row.detail().isEmpty() ? 0 : GAP + width(row.detail()));
			width = Math.max(width, Math.max(name, width(time(row.seconds()))));
		}
		return PAD * 2 + ICON + 5 + width;
	}

	private static int fullHeight(List<Active> rows) {
		return rows.size() * ROW - 4 + PAD * 2;
	}

	static String time(int seconds) {
		return seconds < 3600 ? String.format("%d:%02d", seconds / 60, seconds % 60)
			: String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
	}

	/** Part de la largeur (ou de la hauteur) avant le point d'ancrage : l'affichage grandit vers le centre de l'écran */
	private static float part(char side) {
		return side == 'l' || side == 't' ? 0 : side == 'r' || side == 'b' ? 1 : 0.5f;
	}

	/** Place à l'écran : gardée en fraction de l'écran, donc la même à toutes les résolutions, et toujours entièrement visible */
	public static Bounds bounds(List<Active> rows, int screenW, int screenH) {
		Options o = Options.get();
		int w = Math.round(fullWidth(rows) * o.boosterScale);
		int h = Math.round(fullHeight(rows) * o.boosterScale);
		int x = Math.round(o.boosterX * screenW - part(o.boosterAnchor.charAt(1)) * w);
		int y = Math.round(o.boosterY * screenH - part(o.boosterAnchor.charAt(0)) * h);
		return new Bounds(Mth.clamp(x, MARGIN, Math.max(MARGIN, screenW - w - MARGIN)), Mth.clamp(y, MARGIN, Math.max(MARGIN, screenH - h - MARGIN)), w, h);
	}

	/** Pose le coin haut-gauche ; le point d'ancrage suit le tiers de l'écran où se trouve l'affichage */
	static void place(int x, int y, Bounds b, int screenW, int screenH) {
		Options o = Options.get();
		int left = Mth.clamp(x, MARGIN, Math.max(MARGIN, screenW - b.width() - MARGIN));
		int top = Mth.clamp(y, MARGIN, Math.max(MARGIN, screenH - b.height() - MARGIN));
		float cx = left + b.width() / 2f;
		float cy = top + b.height() / 2f;
		char v = cy < screenH / 3f ? 't' : cy > screenH * 2 / 3f ? 'b' : 'm';
		char h = cx < screenW / 3f ? 'l' : cx > screenW * 2 / 3f ? 'r' : 'c';
		o.boosterAnchor = "" + v + h;
		o.boosterX = (left + part(h) * b.width()) / screenW;
		o.boosterY = (top + part(v) * b.height()) / screenH;
	}

	static void draw(GuiGraphicsExtractor g, List<Active> rows, Bounds b) {
		Options o = Options.get();
		var font = Minecraft.getInstance().font;
		int color = COLORS[Math.floorMod(o.boosterColor, COLORS.length)];
		g.pose().pushMatrix();
		g.pose().translate(b.x(), b.y());
		g.pose().scale(o.boosterScale);
		if (o.boosterBackground) panel(g, fullWidth(rows), fullHeight(rows));
		int left = PAD + ICON + 5;
		int y = PAD;
		for (Active row : rows) {
			g.item(row.icon(), PAD + 1, y + 1);
			g.text(font, text(row.name()), left, y, color, !o.boosterBackground);
			if (!row.detail().isEmpty()) g.text(font, text(row.detail()), left + width(row.name()) + GAP, y, WHITE, !o.boosterBackground);
			g.text(font, text(time(row.seconds())), left, y + 9, WHITE, !o.boosterBackground);
			y += ROW;
		}
		g.pose().popMatrix();
	}

	/** Fond et bordure aux coins arrondis, en quarts de pixel */
	private static void panel(GuiGraphicsExtractor g, int width, int height) {
		int unit = 4;
		int w = width * unit;
		int h = height * unit;
		int r = RADIUS * unit;
		g.pose().pushMatrix();
		g.pose().scale(1f / unit);
		for (int i = 0; i < r; i++) {
			int out = inset(i, r);
			// Bord intérieur de la bordure : même arrondi, un pixel plus loin ; dans son épaisseur, elle prend toute la bande
			int in = i < unit ? w / 2 : unit + inset(i - unit, r - unit);
			for (int y : new int[] {i, h - 1 - i}) band(g, y, y + 1, out, in, w);
		}
		band(g, r, h - r, 0, unit, w);
		g.pose().popMatrix();
	}

	private static int inset(int i, int r) {
		float d = r - i - 0.5f;
		return Math.round(r - (float) Math.sqrt(r * r - d * d));
	}

	private static void band(GuiGraphicsExtractor g, int y0, int y1, int out, int in, int w) {
		g.fill(out, y0, w - out, y1, BACKGROUND);
		g.fill(out, y0, in, y1, BORDER);
		g.fill(w - in, y0, w - out, y1, BORDER);
	}
}
