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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Ajoute l'œuf, les expéditions et la niniche au bout de la barre du haut de Lostgard (le nom d'une barre de boss, fait par MythicHUD).
 * La même ligne y est écrite 4 fois, l'une sur l'autre (fond-b, fond-a, ombre, texte), chacune entre deux espaces négatifs qui la
 * centrent et ramènent à zéro sa largeur. On prolonge les 4 avec les mêmes caractères, donc le même fond et la même police ;
 * la place des icônes reste vide dans le texte et les objets y sont dessinés par-dessus.
 */
public final class TopBar {
	private static final String LINE = "/fonts/lostgard-ligne/";
	private static final FontDescription SPACES = new FontDescription.Resource(Identifier.fromNamespaceAndPath("lghud", "spaces"));
	/** Bords de chaque case, relevés avec l'espion */
	private static final String LEFT = "\ue2f6\ue2f0";
	private static final String GAP = "\ue2f3";
	private static final String RIGHT = "\ue2f1\ue2f7";
	private static final int GREEN = 0xB6F09C;
	/** Selon le nombre d'expéditions ou de familiers encore attendus : 1, 2, 3 */
	private static final int[] LEFT_COLORS = {0xFFF176, 0xFFAE57, 0xFF7070};
	private static final String MARK = "lghud:";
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

	/** Une case ajoutée : temps vide = tout est fini, à récupérer */
	public record Cell(ItemStack icon, String time, int color) {
	}

	private static List<Cell> cells = List.of();
	private static Component source;
	private static Component result;
	private static String label = "";
	private static List<Place> places = List.of();
	private static long builtAt;
	private static boolean logged;
	private static boolean failed;

	private TopBar() {
	}

	private static List<Cell> cells() {
		if (!LgHud.onLostgard()) return List.of();
		Options options = Options.get();
		List<Cell> list = new ArrayList<>();
		if (options.egg && !Egg.icon().isEmpty()) list.add(cell(Egg.icon(), Egg.seconds(), 1));
		if (options.trips && Pets.hasTrips()) list.add(cell(PackItems.trips(), Pets.tripsSeconds(options.lastTrip), Pets.tripsLeft()));
		if (options.kennel && Pets.resting() > 0) list.add(cell(PackItems.kennel(), Pets.restSeconds(), Pets.resting()));
		return list;
	}

	private static Cell cell(ItemStack icon, int seconds, int left) {
		if (seconds == 0) return new Cell(icon, "", GREEN);
		return new Cell(icon, time(seconds), LEFT_COLORS[Math.clamp(left, 1, LEFT_COLORS.length) - 1]);
	}

	/** Nom de la barre de boss avec nos cases au bout, ou tel quel si ce n'est pas la barre de Lostgard ou qu'il n'y a rien à montrer */
	public static Component decorate(Component name) {
		if (failed) return name;
		try {
			return extend(name);
		} catch (RuntimeException e) {
			// Barre modifiée par le serveur ou par un autre client (Lunar…) : elle reste comme elle était, les boosters continuent
			failed = true;
			LgHud.LOGGER.error("Barre du haut : impossible d'y ajouter les cases", e);
			return name;
		}
	}

	private static Component extend(Component name) {
		List<Cell> now = cells();
		if (now.isEmpty()) return name;
		StringBuilder key = new StringBuilder();
		for (Cell cell : now) key.append(cell.time()).append('#').append(cell.color()).append(' ');
		if (name == source && label.contentEquals(key) && System.currentTimeMillis() - builtAt < REFRESH_MS) {
			cells = now;
			return result;
		}
		List<Run> runs = new ArrayList<>();
		name.visit((style, text) -> {
			runs.add(new Run(text, style));
			return Optional.empty();
		}, Style.EMPTY);
		// Une autre barre de boss en même temps ne doit pas prendre la place de celle de Lostgard
		if (runs.stream().noneMatch(Run::line)) return name;
		source = name;
		label = key.toString();
		builtAt = System.currentTimeMillis();
		cells = now;
		result = build(Minecraft.getInstance().font, runs, now);
		return result;
	}

	/** Dessine les objets aux places laissées par decorate() */
	public static void draw(GuiGraphicsExtractor graphics, Component text, int x, int y) {
		if (text != result || places.size() != cells.size()) return;
		graphics.nextStratum();
		for (int i = 0; i < places.size(); i++) {
			Place place = places.get(i);
			if (place == null) continue;
			float size = Math.min(16, Math.min(place.width(), place.height()));
			graphics.pose().pushMatrix();
			graphics.pose().translate(x + place.x() + (place.width() - size) / 2, y + place.y() + (place.height() - size) / 2);
			graphics.pose().scale(size / 16);
			graphics.fakeItem(cells.get(i).icon(), 0, 0);
			graphics.pose().popMatrix();
		}
	}

	/** Même écriture que Lostgard, sans les secondes : « 47min », « 1h05min » ; arrondi à la minute du dessus */
	static String time(int seconds) {
		int minutes = (seconds + 59) / 60;
		return minutes < 60 ? minutes + "min" : String.format("%dh%02dmin", minutes / 60, minutes % 60);
	}

	private static Component build(Font font, List<Run> runs, List<Cell> cells) {
		String ready = runs.stream().filter(Run::line).allMatch(r -> has(font, r.style(), "Prêt !")) ? "Prêt !" : "0min";
		MutableComponent shown = Component.empty();
		MutableComponent measured = Component.empty();
		for (int i = 0; i < runs.size(); ) {
			Run run = runs.get(i);
			if (!run.line()) {
				add(Component.literal(run.text()).withStyle(run.style()), shown, measured);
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
			boolean shadow = run.font().endsWith("/ombre");
			MutableComponent ours = Component.empty();
			MutableComponent oursMeasured = Component.empty();
			for (int c = 0; c < cells.size(); c++) {
				Cell cell = cells.get(c);
				Component mark = Component.literal(icon).withStyle(style.withInsertion(run.font().endsWith("/texte") ? MARK + c : null));
				add(Component.literal(LEFT).withStyle(style), ours, oursMeasured);
				ours.append(background ? mark : space(font.width(mark)));
				oursMeasured.append(mark);
				String text = cell.time().isEmpty() ? ready : cell.time();
				add(Component.literal(GAP + text + RIGHT).withStyle(style.withColor(shadow ? darker(cell.color()) : cell.color())), ours, oursMeasured);
			}
			// Nos cases élargissent la ligne : la moitié à gauche, le reste à droite, et la largeur totale ne change pas
			int added = font.width(oursMeasured);
			add(space(-(added / 2)), shown, measured);
			for (; i < stop; i++) add(Component.literal(runs.get(i).text()).withStyle(runs.get(i).style()), shown, measured);
			shown.append(ours);
			measured.append(oursMeasured);
			add(space(-(added - added / 2)), shown, measured);
		}
		Place[] found = new Place[cells.size()];
		font.prepareText(measured.getVisualOrderText(), 0, 0, -1, false, false, 0).visit(new Font.GlyphVisitor() {
			@Override
			public void acceptGlyph(TextRenderable.Styled glyph) {
				String mark = glyph.style().getInsertion();
				if (mark == null || !mark.startsWith(MARK)) return;
				float y = glyph.top() > CODED_Y ? REAL_Y : glyph.top();
				found[Integer.parseInt(mark.substring(MARK.length()))] = new Place(glyph.left(), y, glyph.right() - glyph.left(), glyph.bottom() - glyph.top());
			}
		});
		places = Arrays.asList(found);
		if (!logged) {
			logged = true;
			LgHud.LOGGER.info("Cases ajoutées à la barre de Lostgard, icônes en {}", places);
		}
		return shown;
	}

	private static void add(Component part, MutableComponent shown, MutableComponent measured) {
		shown.append(part);
		measured.append(part);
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

	/** Places des icônes (tests) */
	public static List<Place> places() {
		return places;
	}
}
