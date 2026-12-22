package fr.alykell.lghud;

import fr.alykell.lghud.mixin.FontAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.SpecialGlyphs;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Ajoute l'œuf au bout de la barre du haut de Lostgard (le nom d'une barre de boss, fait par MythicHUD).
 * La même ligne y est écrite 4 fois, l'une sur l'autre (fond-b, fond-a, ombre, texte), chacune entre deux espaces négatifs qui la
 * centrent et ramènent à zéro sa largeur. On prolonge les 4 avec les mêmes caractères, donc le même fond et la même police ;
 * la place de l'icône reste vide dans le texte et l'objet y est dessiné par-dessus.
 */
public final class EggBar {
	private static final String LINE = "/fonts/lostgard-ligne/";
	private static final FontDescription SPACES = new FontDescription.Resource(Identifier.fromNamespaceAndPath("lghud", "spaces"));
	/** Bords de chaque case, relevés avec l'espion */
	private static final String LEFT = "\ue2f6\ue2f0";
	private static final String GAP = "\ue2f3";
	private static final String RIGHT = "\ue2f1\ue2f7";
	private static final int COLOR = 0xB6F09C;
	private static final String MARK = "lghud:oeuf";
	private static final long REFRESH_MS = 1_000;
	/**
	 * Les polices de Lostgard ont une hauteur codée (y = 126507) que les shaders de son pack ramènent en haut de l'écran.
	 * Un objet n'y passe pas : place réelle des icônes, mesurée sur une capture (4 px du haut de l'écran, le nom de la barre est à 3 px).
	 */
	private static final float CODED_Y = 1_000;
	private static final float REAL_Y = 1;

	private record Run(String text, Style style) {
		String font() {
			return style.getFont() instanceof FontDescription.Resource(Identifier id) ? id.toString() : "";
		}

		boolean line() {
			return font().contains(LINE);
		}
	}

	/** Place de l'icône, par rapport au début du texte */
	public record Place(float x, float y, float width, float height) {
	}

	private static Component source;
	private static Component result;
	private static String label = "";
	private static Place place;
	private static long builtAt;
	private static boolean logged;

	private EggBar() {
	}

	/** Nom de la barre de boss avec l'œuf au bout, ou tel quel si ce n'est pas la barre de Lostgard ou qu'aucun œuf n'éclot */
	public static Component decorate(Component name) {
		if (Egg.icon().isEmpty()) return name;
		int left = Egg.seconds();
		String now = left == 0 ? "" : time(left);
		if (name == source && now.equals(label) && System.currentTimeMillis() - builtAt < REFRESH_MS) return result;
		List<Run> runs = new ArrayList<>();
		name.visit((style, text) -> {
			runs.add(new Run(text, style));
			return Optional.empty();
		}, Style.EMPTY);
		// Une autre barre de boss en même temps ne doit pas prendre la place de celle de Lostgard
		if (runs.stream().noneMatch(Run::line)) return name;
		source = name;
		label = now;
		builtAt = System.currentTimeMillis();
		place = null;
		result = build(Minecraft.getInstance().font, runs, now);
		return result;
	}

	/** Dessine l'œuf à la place laissée par decorate() */
	public static void draw(GuiGraphicsExtractor graphics, Component text, int x, int y) {
		ItemStack egg = Egg.icon();
		if (text != result || place == null || egg.isEmpty()) return;
		float size = Math.min(16, Math.min(place.width(), place.height()));
		graphics.nextStratum();
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + place.x() + (place.width() - size) / 2, y + place.y() + (place.height() - size) / 2);
		graphics.pose().scale(size / 16);
		graphics.fakeItem(egg, 0, 0);
		graphics.pose().popMatrix();
	}

	/** Même écriture que Lostgard, sans les secondes : « 47min », « 1h05min » ; arrondi à la minute du dessus */
	static String time(int seconds) {
		int minutes = (seconds + 59) / 60;
		return minutes < 60 ? minutes + "min" : String.format("%dh%02dmin", minutes / 60, minutes % 60);
	}

	private static Component build(Font font, List<Run> runs, String time) {
		if (time.isEmpty()) time = runs.stream().filter(Run::line).allMatch(r -> has(font, r.style(), "Prêt !")) ? "Prêt !" : "0min";
		MutableComponent shown = Component.empty();
		MutableComponent measured = Component.empty();
		for (int i = 0; i < runs.size(); ) {
			Run run = runs.get(i);
			if (!run.line()) {
				Component same = Component.literal(run.text()).withStyle(run.style());
				shown.append(same);
				measured.append(same);
				i++;
				continue;
			}
			// Tous les morceaux d'une même couche se suivent
			int stop = i;
			String icon = "";
			while (stop < runs.size() && runs.get(stop).font().equals(run.font())) {
				icon = lastIcon(runs.get(stop++).text(), icon);
			}
			Style style = runs.get(stop - 1).style();
			boolean background = run.font().contains("/fond");
			int color = run.font().endsWith("/ombre") ? darker(COLOR) : COLOR;
			Component left = Component.literal(LEFT).withStyle(style);
			Component mark = Component.literal(icon).withStyle(style.withInsertion(run.font().endsWith("/texte") ? MARK : null));
			Component right = Component.literal(GAP + time + RIGHT).withStyle(style.withColor(color));
			int iconWidth = font.width(mark);
			int added = font.width(left) + iconWidth + font.width(right);
			// La case en plus élargit la ligne : la moitié à gauche, le reste à droite, et la largeur totale ne change pas
			Component before = space(-(added / 2));
			Component after = space(-(added - added / 2));
			shown.append(before);
			measured.append(before);
			for (; i < stop; i++) {
				Component same = Component.literal(runs.get(i).text()).withStyle(runs.get(i).style());
				shown.append(same);
				measured.append(same);
			}
			shown.append(left).append(background ? mark : space(iconWidth)).append(right).append(after);
			measured.append(left).append(mark).append(right).append(after);
		}
		font.prepareText(measured.getVisualOrderText(), 0, 0, -1, false, false, 0).visit(new Font.GlyphVisitor() {
			@Override
			public void acceptGlyph(TextRenderable.Styled glyph) {
				if (MARK.equals(glyph.style().getInsertion())) {
					float y = glyph.top() > CODED_Y ? REAL_Y : glyph.top();
					place = new Place(glyph.left(), y, glyph.right() - glyph.left(), glyph.bottom() - glyph.top());
				}
			}
		});
		if (!logged) {
			logged = true;
			LgHud.LOGGER.info("Œuf ajouté à la barre de Lostgard, icône en {}", place);
		}
		return shown;
	}

	/** Dernière icône de la ligne : son fond et sa largeur servent de modèle */
	private static String lastIcon(String text, String before) {
		String icon = before;
		for (char c : text.toCharArray()) if (c >= '\ue200' && c < '\ue2f0') icon = String.valueOf(c);
		return icon;
	}

	private static boolean has(Font font, Style style, String text) {
		var glyphs = ((FontAccessor) font).lghud$glyphs(style.getFont());
		return text.codePoints().allMatch(c -> glyphs.getGlyph(c).info() != SpecialGlyphs.MISSING);
	}

	private static int darker(int color) {
		return (color >> 2) & 0x3F3F3F;
	}

	/** Espace de n pixels (assets/lghud/font/spaces.json : U+E001 à U+E080 en positif, U+F001 à U+F080 en négatif, par puissances de 2) */
	private static Component space(int pixels) {
		StringBuilder text = new StringBuilder();
		int left = Math.abs(pixels);
		for (int step = 128; step > 0; step /= 2) {
			for (; left >= step; left -= step) text.append((char) ((pixels < 0 ? 0xF000 : 0xE000) + step));
		}
		return Component.literal(text.toString()).withStyle(Style.EMPTY.withFont(SPACES).withShadowColor(0));
	}

	/** Place de l'icône (tests) */
	public static Place place() {
		return place;
	}
}
