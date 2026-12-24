package fr.alykell.lghud;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.config.ModuleSettings;
import fr.alykell.aloria.hud.module.HudModule;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Scoreboard des familiers : même présentation que celui de Lostgard (logo, fond et police du jeu), dont il prend la place
 * quand quelque chose est en cours ou à récupérer. Il passe devant les quêtes, jamais devant un événement. Module d'Aloria HUD.
 */
public final class PetsPanel extends HudModule {
	/** Image du logo dans la police du pack (première ligne du scoreboard de Lostgard) */
	private static final String LOGO = "\u5f3c";
	/** Ce qui fait reconnaître le scoreboard des quêtes : tout autre (classement d'un événement…) garde sa place */
	private static final Pattern QUESTS = Pattern.compile("quête|/quests?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final int PAD = 4;
	private static final int ROW = 11;
	private static final int ICON = 10;
	private static final int INDENT = 8;
	/** Entre deux familiers de la niniche */
	private static final int GAP = 6;
	/** Avant chaque partie */
	private static final int SPACE = 3;
	/** Bande plus foncée en haut du scoreboard, que le logo recouvre */
	private static final int STRIP = 10;

	/**
	 * Logo écrit sur la première ligne, comme dans le scoreboard du jeu ; son image a des marges vides : partie visible
	 * au-dessus du fond, mesurée sur une capture. Le texte commence à la troisième ligne.
	 */
	private static final int LOGO_ABOVE = 23;
	private static final int HEADER = STRIP + 18;
	/** Haut du fond de celui des quêtes (6 lignes), par rapport au milieu de l'écran : le nôtre commence à la même hauteur */
	private static final int BASE_TOP = 6 * 9 / 3 - 6 * 9 - STRIP;

	private static final int WHITE = 0xFFFFFFFF;
	private static final int GREY = 0xFFDBDBDB;
	private static final int DONE = 0xFF7CF25A;
	private static final int TIME = 0xFFFFF176;
	private static final int TRIPS = 0xFFFFA940;
	private static final int KENNEL = 0xFF5CE6C8;
	private static final int EGG = 0xFFD79BFF;
	private static final int TIRED = 0xFFFF6B6B;

	/** Zone d'une expédition : nom court, reconnu dans la destination */
	private record Zone(String place, String name, int color) {
	}

	private static final List<Zone> ZONES = List.of(
		new Zone("toundra", "Nordique", 0xFF9ADCFF),
		new Zone("forêt", "Verdoyant", 0xFF8FE388),
		new Zone("volcan", "Désertique", 0xFFF5C46B)
	);

	/** Morceau d'une ligne : un texte, ou un objet dessiné à sa place (texte = son nom, pour les tests) */
	private record Part(Component text, int color, ItemStack icon, String label) {
		int width(Font font) {
			return icon.isEmpty() ? font.width(text) : ICON + 1;
		}
	}

	private static final class Line {
		private final int indent;
		private final boolean heading;
		private final List<Part> parts = new ArrayList<>();

		Line(int indent, boolean heading) {
			this.indent = indent;
			this.heading = heading;
		}

		Line text(String text, int color) {
			return text(Component.literal(text), color);
		}

		Line text(Component text, int color) {
			parts.add(new Part(text, color, ItemStack.EMPTY, text.getString()));
			return this;
		}

		Line icon(ItemStack icon, String label) {
			parts.add(new Part(Component.empty(), WHITE, icon, "[" + label + "]"));
			return this;
		}

		int width(Font font) {
			return indent + parts.stream().mapToInt(part -> part.width(font)).sum();
		}
	}

	private static PetsPanel instance;
	private static boolean otherLogged;

	private PetsPanel() {
		super("lghud_scoreboard");
	}

	static void register() {
		try {
			PetsPanel panel = new PetsPanel();
			AloriaHud.addModule(panel);
			instance = panel;
		} catch (LinkageError e) {
			// Aloria HUD d'avant cette fonction : tout le reste de LG-HUD marche
			LgHud.LOGGER.error("Aloria HUD est trop ancien pour le scoreboard des familiers : mettre à jour le launcher Aloria");
			return;
		}
		HudElementRegistry.replaceElement(VanillaHudElements.SCOREBOARD, vanilla -> (g, delta) -> {
			if (!replacing(Minecraft.getInstance())) vanilla.extractRenderState(g, delta);
		});
	}

	/** Le même interrupteur que celui du menu d'Aloria HUD */
	static boolean shown() {
		return instance != null && AloriaHud.config().get(instance).enabled;
	}

	static void toggle() {
		if (instance == null) return;
		ModuleSettings settings = AloriaHud.config().get(instance);
		settings.enabled = !settings.enabled;
		AloriaHud.config().save();
	}

	/** Le nôtre est affiché à la place de celui des quêtes */
	public static boolean replacing(Minecraft mc) {
		return shown() && instance.hasContent(mc) && objective(mc) != null;
	}

	@Override
	public String name() {
		return "Familiers (Lostgard)";
	}

	@Override
	public String hint() {
		return "Prend la place du scoreboard de Lostgard quand un oeuf, une expédition ou un repos est en cours.";
	}

	@Override
	public String category() {
		return "game";
	}

	@Override
	public ModuleSettings defaults() {
		return new ModuleSettings(false, -1f, -1f);
	}

	@Override
	public String fixedAnchor() {
		return "tr";
	}

	/**
	 * Contre le bord droit, à la hauteur du scoreboard des quêtes. Aloria HUD garde les places en fraction de l'écran :
	 * tant que le joueur n'a pas déplacé le nôtre, on la recalcule, sinon il glisserait en changeant la taille de la fenêtre.
	 */
	@Override
	public float[] naturalAnchor(int screenW, int screenH) {
		float[] place = {screenW - 1, Math.max(0, screenH / 2 + BASE_TOP - LOGO_ABOVE)};
		if (screenW <= 0 || screenH <= 0) return place;
		ModuleSettings settings = AloriaHud.config().get(this);
		Options options = Options.get();
		// 0,5 : place d'origine de la première version, centrée
		boolean moved = settings.y >= 0 && settings.y != options.scoreboardY && !(options.scoreboardY < 0 && settings.y == 0.5f);
		if (moved) return place;
		settings.x = -1;
		settings.y = -1;
		float y = place[1] / screenH;
		if (y != options.scoreboardY) {
			options.scoreboardY = y;
			options.save();
		}
		return place;
	}

	@Override
	public boolean styled() {
		return false;
	}

	@Override
	public boolean hasContent(Minecraft mc) {
		if (mc.player == null || !LgHud.onLostgard() || Egg.icon().isEmpty() && !Pets.hasTrips() && Pets.resting() == 0) return false;
		return objective(mc) == null || quests(mc);
	}

	private static Objective objective(Minecraft mc) {
		return mc.level == null ? null : mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
	}

	/** Scoreboard affiché : celui des quêtes ? Un autre est noté une fois dans le journal, pour apprendre à le reconnaître */
	private static boolean quests(Minecraft mc) {
		Scoreboard board = mc.level.getScoreboard();
		List<String> lines = board.listPlayerScores(objective(mc)).stream().filter(e -> !e.isHidden())
			.sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
			.map(e -> PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString()).toList();
		boolean quests = lines.stream().anyMatch(line -> QUESTS.matcher(line).find());
		if (!quests && !lines.isEmpty() && !otherLogged) LgHud.LOGGER.info("Scoreboard laissé en place : {}", lines);
		otherLogged = !quests && !lines.isEmpty();
		return quests;
	}

	private static List<Line> lines(Minecraft mc, boolean preview) {
		boolean here = mc.player != null && LgHud.onLostgard();
		long now = System.currentTimeMillis();
		List<Pets.Trip> trips = here ? Pets.trips() : List.of();
		List<Pets.Rest> rests = here ? Pets.rests() : List.of();
		boolean egg = here && !Egg.icon().isEmpty();
		List<Line> lines = new ArrayList<>();
		if (!trips.isEmpty()) lines.add(new Line(0, true).text("Expéditions :", TRIPS));
		for (Pets.Trip trip : trips) {
			Zone zone = ZONES.stream().filter(z -> trip.place().toLowerCase(java.util.Locale.ROOT).contains(z.place())).findFirst().orElse(null);
			Line line = new Line(INDENT, false).text("- ", TRIPS);
			if (zone != null) line.text(zone.name(), zone.color());
			else line.text(trip.place().isEmpty() ? "Expédition" : trip.place(), GREY);
			if (!trip.icons().isEmpty()) {
				line.text(" → ", GREY);
				for (String icon : trip.icons()) line.icon(PackItems.button(icon), icon);
			} else if (!trip.pets().isEmpty()) {
				line.text(" → " + trip.pets(), GREY);
			}
			int seconds = Pets.secondsTo(trip.end());
			lines.add(line.text(" : ", GREY).text(seconds == 0 ? "Rentrée !" : TopBar.time(seconds), seconds == 0 ? DONE : TIME));
		}
		if (!rests.isEmpty()) {
			lines.add(new Line(0, true).text("Niniche :", KENNEL));
			Line line = new Line(INDENT, false);
			for (Pets.Rest rest : rests) {
				if (!line.parts.isEmpty()) line.text("  ", GREY);
				if (rest.icon().isEmpty()) line.icon(PackItems.kennel(), "?");
				else line.icon(PackItems.button(rest.icon()), rest.icon());
				int seconds = Pets.secondsTo(rest.end());
				int energy = (int) rest.energyAt(now);
				// Énergie inconnue tant que le menu de la niniche n'a pas été ouvert : le temps restant
				String text = seconds == 0 ? "100/100" : energy < 0 ? TopBar.time(seconds) : Math.min(energy, 99) + "/100";
				line.text(" " + text, seconds == 0 ? DONE : energy < 0 ? TIME : energy < 34 ? TIRED : energy < 67 ? TRIPS : TIME);
			}
			lines.add(line);
		}
		if (egg) {
			Line line = new Line(0, true).text("Éclosion : ", EGG).icon(Egg.icon(), "oeuf")
				.text(" " + (Egg.seconds() == 0 ? "Prêt !" : TopBar.time(Egg.seconds())), Egg.seconds() == 0 ? DONE : TIME);
			if (Egg.jam() > 0 || Egg.shiny()) {
				line.text(" (", GREY);
				if (Egg.jam() > 0) line.text("+" + Egg.jam() + " ", EGG).icon(PackItems.jam(), "confiture");
				if (Egg.jam() > 0 && Egg.shiny()) line.text(" & ", GREY);
				if (Egg.shiny()) line.text("1 ", EGG).icon(PackItems.shiny(), "poudre");
				line.text(")", GREY);
			}
			lines.add(line);
		}
		if (lines.isEmpty()) {
			if (!preview) return lines;
			// Objets du jeu : hors de Lostgard, le pack et ses textures ne sont pas là
			lines.add(new Line(0, true).text("Expéditions :", TRIPS));
			lines.add(new Line(INDENT, false).text("- ", TRIPS).text("Nordique", ZONES.get(0).color()).text(" → ", GREY).icon(new ItemStack(Items.FEATHER), "").icon(new ItemStack(Items.AMETHYST_SHARD), "").text(" : ", GREY).text("7h45min", TIME));
			lines.add(new Line(INDENT, false).text("- ", TRIPS).text("Verdoyant", ZONES.get(1).color()).text(" → ", GREY).icon(new ItemStack(Items.FEATHER), "").text(" : ", GREY).text("Rentrée !", DONE));
			lines.add(new Line(0, true).text("Éclosion : ", EGG).icon(new ItemStack(Items.EGG), "").text(" 47min", TIME));
			return lines;
		}
		return lines;
	}

	/** Texte de chaque ligne, objets entre crochets (tests) */
	public static List<String> rows() {
		return lines(Minecraft.getInstance(), false).stream().map(line -> " ".repeat(line.indent / 4) + String.join("", line.parts.stream().map(Part::label).toList())).toList();
	}

	/** Vrai avec le pack de Lostgard ; sans lui, le caractère du logo est une petite lettre chinoise */
	private static boolean logo(Font font) {
		boolean[] big = {false};
		font.prepareText(Component.literal(LOGO).getVisualOrderText(), 0, 0, -1, false, false, 0).visit(new Font.GlyphVisitor() {
			@Override
			public void acceptGlyph(TextRenderable.Styled glyph) {
				big[0] = glyph.bottom() - glyph.top() > 16;
			}
		});
		return big[0];
	}

	@Override
	public int width(Minecraft mc, ModuleSettings s, boolean preview) {
		int width = mc.font.width(LOGO);
		for (Line line : lines(mc, preview)) width = Math.max(width, line.width(mc.font));
		return width + PAD * 2;
	}

	@Override
	public int height(Minecraft mc, ModuleSettings s, boolean preview) {
		boolean logo = logo(mc.font);
		List<Line> lines = lines(mc, preview);
		int headings = (int) lines.stream().filter(line -> line.heading).count();
		return (logo ? LOGO_ABOVE + HEADER : STRIP + 3) + lines.size() * ROW + Math.max(0, headings - 1) * SPACE + 1;
	}

	@Override
	public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
		int width = width(mc, s, preview);
		int height = height(mc, s, preview);
		boolean logo = logo(mc.font);
		int top = logo ? LOGO_ABOVE : 0;
		g.fill(0, top, width, top + STRIP, mc.options.getBackgroundColor(0.4f));
		g.fill(0, top + STRIP, width, height, mc.options.getBackgroundColor(0.3f));
		if (!logo) g.centeredText(mc.font, Component.literal("Lostgard"), width / 2, top + 1, WHITE);
		else g.text(mc.font, Component.literal(LOGO), (width - mc.font.width(LOGO)) / 2, top + STRIP, WHITE, false);
		int y = top + (logo ? HEADER : STRIP + 3);
		boolean first = true;
		for (Line line : lines(mc, preview)) {
			if (line.heading && !first) y += SPACE;
			first = false;
			int x = PAD + line.indent;
			for (Part part : line.parts) {
				if (part.icon().isEmpty()) {
					g.text(mc.font, part.text(), x, y, part.color(), false);
				} else {
					g.pose().pushMatrix();
					g.pose().translate(x, y - 1);
					g.pose().scale(ICON / 16f);
					g.fakeItem(part.icon(), 0, 0);
					g.pose().popMatrix();
				}
				x += part.width(mc.font);
			}
			y += ROW;
		}
	}
}
