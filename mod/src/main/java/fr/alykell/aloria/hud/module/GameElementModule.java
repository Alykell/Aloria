package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.Fonts;
import fr.alykell.aloria.hud.Gfx;
import fr.alykell.aloria.hud.mixin.BossOverlayAccessor;
import fr.alykell.aloria.hud.mixin.ChatMessagesAccessor;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;
//#if MC >= 12002
import net.minecraft.world.scores.DisplaySlot;
//#endif
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Élément du jeu lui-même (tableau des scores, chat, barres de boss) : Aloria ne le dessine pas, il le déplace et
 * l'agrandit (mixins, voir GameElements). Activé = position et taille d'Aloria ; désactivé = place habituelle.
 * Dans la disposition et le menu, l'aperçu montre l'élément tel qu'il est en ce moment (ou un exemple).
 */
public abstract class GameElementModule extends HudModule {
	/** Point de l'élément qui reste fixe (ex. bord droit au milieu pour le tableau des scores) */
	private final String anchor;

	protected GameElementModule(String id, String anchor) {
		super(id);
		this.anchor = anchor;
	}

	@Override
	public String category() {
		return "game";
	}

	@Override
	public String fixedAnchor() {
		return anchor;
	}

	@Override
	public boolean styled() {
		return false;
	}

	@Override
	public String hint() {
		return Tr.tr("game.element.hint");
	}

	@Override
	public ModuleSettings defaults() {
		// x < 0 : à sa place habituelle, calculée selon la taille de l'écran (HudRenderer.bounds)
		ModuleSettings s = new ModuleSettings(false, -1f, -1f);
		s.anchor = anchor;
		s.anchored = true;
		return s;
	}

	/** En jeu, rien à dessiner : c'est le jeu qui dessine l'élément */
	@Override
	public boolean hasContent(Minecraft mc) {
		return false;
	}

	/** Place habituelle du point d'ancrage, en pixels de l'interface */
	@Override
	public abstract float[] naturalAnchor(int screenW, int screenH);

	protected static void line(GuiGraphicsExtractor g, Minecraft mc, String text, int x, int y, int color) {
		Fonts.draw(g, mc, Fonts.MINECRAFT, text, x, y, color, false);
	}

	protected static int width(Minecraft mc, String text) {
		return Fonts.width(mc, Fonts.MINECRAFT, text);
	}

	/** Texte du jeu (couleurs et polices des serveurs comprises) */
	protected static void component(GuiGraphicsExtractor g, Minecraft mc, Component text, int x, int y, int color, boolean shadow) {
		if (Gfx.opacity > 0.05f) g.text(mc.font, text, x, y, Gfx.fade(color), shadow);
	}

	/**
	 * Tableau des scores : collé au bord droit, au milieu de l'écran. L'aperçu montre celui affiché en ce moment,
	 * sinon un exemple.
	 */
	public static final class Scoreboard extends GameElementModule {
		private static final String[][] SAMPLE = {{"Alykell", "12"}, {"Royer", "9"}, {"mtx", "4"}};

		private record Row(Component name, Component score) {
		}

		private record Sidebar(Component title, List<Row> rows) {
		}

		public Scoreboard() {
			super("scoreboard", "mr");
		}

		@Override
		public float[] naturalAnchor(int screenW, int screenH) {
			return new float[] {screenW - 1, screenH / 2f};
		}

		private static Sidebar sidebar(Minecraft mc) {
			Sidebar current = current(mc);
			if (current != null) return current;
			List<Row> rows = new ArrayList<>();
			for (String[] l : SAMPLE) rows.add(new Row(Component.literal(l[0]), Component.literal(l[1]).withStyle(ChatFormatting.RED)));
			return new Sidebar(Component.literal("Aloria"), rows);
		}

		/** Tableau affiché sur le côté par le jeu, ou null */
		private static @Nullable Sidebar current(Minecraft mc) {
			if (mc.level == null) return null;
			net.minecraft.world.scores.Scoreboard board = mc.level.getScoreboard();
			//#if MC >= 12002
			Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
			//#else
			//$$ Objective objective = board.getDisplayObjective(1);
			//#endif
			if (objective == null) return null;
			List<Row> rows = new ArrayList<>();
			//#if MC >= 12003
			var format = objective.numberFormatOrDefault(net.minecraft.network.chat.numbers.StyledFormat.SIDEBAR_DEFAULT);
			board.listPlayerScores(objective).stream().filter(e -> !e.isHidden())
				.sorted(Comparator.comparingInt(net.minecraft.world.scores.PlayerScoreEntry::value).reversed()
					.thenComparing(net.minecraft.world.scores.PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER))
				.limit(15)
				.forEach(e -> rows.add(new Row(PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()), e.formatValue(format))));
			//#else
			//$$ board.getPlayerScores(objective).stream().filter(sc -> sc.getOwner() != null && !sc.getOwner().startsWith("#"))
			//$$ 	.sorted(Comparator.comparingInt(net.minecraft.world.scores.Score::getScore).reversed()
			//$$ 		.thenComparing(net.minecraft.world.scores.Score::getOwner, String.CASE_INSENSITIVE_ORDER))
			//$$ 	.limit(15)
			//$$ 	.forEach(sc -> rows.add(new Row(PlayerTeam.formatNameForTeam(board.getPlayersTeam(sc.getOwner()), Component.literal(sc.getOwner())),
			//$$ 		Component.literal(String.valueOf(sc.getScore())).withStyle(ChatFormatting.RED))));
			//#endif
			return new Sidebar(objective.getDisplayName(), rows);
		}

		private static int width(Minecraft mc, Sidebar sidebar) {
			int w = mc.font.width(sidebar.title());
			int gap = mc.font.width(": ");
			for (Row row : sidebar.rows()) w = Math.max(w, mc.font.width(row.name()) + gap + mc.font.width(row.score()));
			return w + 4;
		}

		@Override
		public int width(Minecraft mc, ModuleSettings s, boolean preview) {
			return width(mc, sidebar(mc));
		}

		@Override
		public int height(Minecraft mc, ModuleSettings s, boolean preview) {
			return (sidebar(mc).rows().size() + 1) * 9 + 1;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
			Sidebar sidebar = sidebar(mc);
			int w = width(mc, sidebar);
			int h = (sidebar.rows().size() + 1) * 9 + 1;
			g.fill(0, 0, w, 10, Gfx.fade(0x66000000));
			g.fill(0, 10, w, h, Gfx.fade(0x4C000000));
			component(g, mc, sidebar.title(), (w - mc.font.width(sidebar.title())) / 2, 1, 0xFFFFFFFF, false);
			for (int i = 0; i < sidebar.rows().size(); i++) {
				Row row = sidebar.rows().get(i);
				int y = 10 + i * 9;
				component(g, mc, row.name(), 2, y, 0xFFFFFFFF, false);
				component(g, mc, row.score(), w - 2 - mc.font.width(row.score()), y, 0xFFFFFFFF, false);
			}
		}
	}

	/** Chat : en bas à gauche, au-dessus du champ de saisie. L'aperçu montre les cinq derniers messages, sinon un exemple. */
	public static final class Chat extends GameElementModule {
		private static final String[] SAMPLE = {"<Royer> on se rejoint au nether ?", "<Alykell> j'arrive", "<mtx> gg"};
		private static final int LINES = 5;

		public Chat() {
			super("chat", "bl");
		}

		@Override
		public float[] naturalAnchor(int screenW, int screenH) {
			return new float[] {0, screenH - 40};
		}

		/** Du plus ancien au plus récent */
		private static List<Component> messages(Minecraft mc) {
			List<Component> lines = new ArrayList<>();
			var all = ((ChatMessagesAccessor) mc.gui.hud.getChat()).aloria$messages();
			for (int i = Math.min(LINES, all.size()) - 1; i >= 0; i--) lines.add(all.get(i).content());
			if (lines.isEmpty()) for (String l : SAMPLE) lines.add(Component.literal(l));
			return lines;
		}

		/** Largeur du chat réglée dans le jeu */
		private static int maxWidth(Minecraft mc) {
			return net.minecraft.client.gui.components.ChatComponent.getWidth(mc.options.chatWidth().get());
		}

		@Override
		public int width(Minecraft mc, ModuleSettings s, boolean preview) {
			int w = 0;
			for (Component l : messages(mc)) w = Math.max(w, mc.font.width(l));
			return Math.max(Math.min(w, maxWidth(mc)) + 8, 160);
		}

		@Override
		public int height(Minecraft mc, ModuleSettings s, boolean preview) {
			return messages(mc).size() * 9;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
			List<Component> lines = messages(mc);
			int w = width(mc, s, true);
			g.fill(0, 0, w, lines.size() * 9, Gfx.fade(0x80000000));
			for (int i = 0; i < lines.size(); i++) {
				// Trop long : coupé à la largeur du chat
				var line = Language.getInstance().getVisualOrder(mc.font.substrByWidth(lines.get(i), w - 8));
				if (Gfx.opacity > 0.05f) g.text(mc.font, line, 4, i * 9 + 1, Gfx.fade(0xFFFFFFFF), true);
			}
		}
	}

	/** Barres de boss : en haut, au centre. L'aperçu montre la première affichée, sinon celle de l'Ender Dragon. */
	public static final class BossBars extends GameElementModule {
		private static @Nullable LerpingBossEvent dragon;

		public BossBars() {
			super("bossbar", "tc");
		}

		@Override
		public float[] naturalAnchor(int screenW, int screenH) {
			return new float[] {screenW / 2f, 0};
		}

		private static LerpingBossEvent event(Minecraft mc) {
			var events = ((BossOverlayAccessor) mc.gui.hud.getBossOverlay()).aloria$events();
			if (!events.isEmpty()) return events.values().iterator().next();
			if (dragon == null) {
				dragon = new LerpingBossEvent(new UUID(0, 0), Component.translatable("entity.minecraft.ender_dragon"), 0.66f,
					BossEvent.BossBarColor.PINK, BossEvent.BossBarOverlay.PROGRESS, false, false, false);
			}
			return dragon;
		}

		@Override
		public int width(Minecraft mc, ModuleSettings s, boolean preview) {
			return Math.max(182, mc.font.width(event(mc).getName()));
		}

		@Override
		public int height(Minecraft mc, ModuleSettings s, boolean preview) {
			return 19;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
			LerpingBossEvent event = event(mc);
			int w = width(mc, s, preview);
			component(g, mc, event.getName(), (w - mc.font.width(event.getName())) / 2, 3, 0xFFFFFFFF, true);
			// La barre du jeu lui-même (ses images, celles d'un pack de serveur comprises) ; pas de fondu possible
			if (Gfx.opacity > 0.6f) ((BossOverlayAccessor) mc.gui.hud.getBossOverlay()).aloria$drawBar(g, (w - 182) / 2, 12, event);
		}
	}
}
