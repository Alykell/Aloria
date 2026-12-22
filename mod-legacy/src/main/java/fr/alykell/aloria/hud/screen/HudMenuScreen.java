package fr.alykell.aloria.hud.screen;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Colors;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.G;
import fr.alykell.aloria.hud.Gfx;
import fr.alykell.aloria.hud.LegacyOptions;
import fr.alykell.aloria.hud.ModrinthPack;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.UiAtlas.Icon;
import fr.alykell.aloria.hud.Visual;
import fr.alykell.aloria.hud.config.GlobalSettings;
import fr.alykell.aloria.hud.config.ModuleSettings;
import fr.alykell.aloria.hud.config.VisualSettings;
import fr.alykell.aloria.hud.module.HudModule;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Menu d'Aloria HUD (1.8.9, même présentation que mod/) : catégories dans une barre à gauche, cartes des modules avec aperçu,
 * modules de rendu (ex-écran Visuel), page des packs de ressources appliqués en une fois, et réglages globaux.
 */
public class HudMenuScreen extends AloriaScreen {
	/** Entrées de la barre latérale ; les deux dernières, sous un trait, ne sont pas des catégories de modules */
	private static final String[][] SIDE = {
		{"all", "menu.tab.all"}, {"info", "menu.tab.info"}, {"pvp", "menu.tab.pvp"}, {"render", "menu.tab.render"}, {"game", "menu.tab.game"},
		{"packs", "menu.tab.packsShort"}, {"general", "menu.tab.general"}
	};
	/** Catégories de modules, dans l'ordre des groupes de « Tous » */
	private static final String[] GROUPS = {"info", "pvp", "render", "game"};
	private static final int GAP = 6;
	private static final int PAD = 11;
	private static final int CARD_H = 80;
	/** Une ligne de réglage tous les 21 px : Bloc visé tient sans défiler */
	private static final int ROW_H = 21;
	private static final int OPTION_ROWS = 9;
	private static final int HEADER_H = 34;

	private String tab = "all";
	private HudModule editing;
	private TextFieldWidget search;
	private int searchW;
	private String query = "";
	/** Packs cochés ou décochés, pas encore appliqués */
	private final Map<ModrinthPack, Boolean> wanted = new LinkedHashMap<>();
	/** Hauteur du contenu de la grille et de sa zone visible (calculées au dessin, pour le défilement) */
	private int gridContent;
	private int gridView;

	/** Interrupteur propre à un module (biome des coordonnées, infos du bloc visé…) */
	private static final class ModuleOption {
		final String key;
		final java.util.function.Predicate<ModuleSettings> get;
		final java.util.function.Consumer<ModuleSettings> toggle;

		ModuleOption(String key, java.util.function.Predicate<ModuleSettings> get, java.util.function.Consumer<ModuleSettings> toggle) {
			this.key = key;
			this.get = get;
			this.toggle = toggle;
		}
	}

	private static List<ModuleOption> moduleOptions(HudModule module) {
		if (module == null) return java.util.Collections.emptyList();
		switch (module.id()) {
			case "coords":
				return java.util.Collections.singletonList(new ModuleOption("showBiome", s -> s.showBiome, s -> s.showBiome = !s.showBiome));
			case "look":
				return java.util.Arrays.asList(
					new ModuleOption("entityModel", s -> s.entityModel, s -> s.entityModel = !s.entityModel),
					new ModuleOption("breedInfo", s -> s.breedInfo, s -> s.breedInfo = !s.breedInfo),
					new ModuleOption("growthInfo", s -> s.growthInfo, s -> s.growthInfo = !s.growthInfo));
			case "gameclock":
				return java.util.Collections.singletonList(new ModuleOption("clockTicks", s -> s.clockTicks, s -> s.clockTicks = !s.clockTicks));
			case "armor":
				return java.util.Collections.singletonList(new ModuleOption("inventoryCount", s -> s.inventoryCount, s -> s.inventoryCount = !s.inventoryCount));
			default:
				return java.util.Collections.emptyList();
		}
	}

	/** Lignes de réglages du module ouvert (pour le défilement) */
	private int optionRows() {
		return OPTION_ROWS + moduleOptions(editing).size();
	}
	private int scroll;
	private int optionsScroll;
	private Picker picker;
	private long appliedAt;
	private TextFieldWidget hexBox;
	private String hexBefore = "";

	/** Couleur à régler par le sélecteur */
	private interface ColorGetter {
		int get();
	}

	private interface ColorSetter {
		void set(int argb);
	}

	private interface Flag {
		boolean get();
	}

	/** Module de la catégorie Rendu : réglages dans un panneau compact (section) ou simple interrupteur */
	private static final class RenderEntry {
		final String id;
		final String nameKey;
		final String hintKey;
		final String section;
		final Flag on;
		final Runnable toggle;

		RenderEntry(String id, String nameKey, String hintKey, String section, Flag on, Runnable toggle) {
			this.id = id;
			this.nameKey = nameKey;
			this.hintKey = hintKey;
			this.section = section;
			this.on = on;
			this.toggle = toggle;
		}
	}

	private static final List<RenderEntry> RENDER = Arrays.asList(
		new RenderEntry("hands", "visual.tab.hands", "render.handsHint", "hands", null, null),
		new RenderEntry("fog", "visual.tab.fog", "render.fogHint", "fog", null, null),
		new RenderEntry("fullbright", "render.fullbright", "visual.fullbrightHint", null,
			() -> v().fullbright, () -> v().fullbright = !v().fullbright),
		new RenderEntry("pumpkin", "render.pumpkin", "visual.hidePumpkinHint", null,
			() -> v().hidePumpkin, () -> v().hidePumpkin = !v().hidePumpkin)
	);

	private static VisualSettings v() {
		return Visual.settings();
	}

	/** Une carte de la grille : un module du HUD ou un module de rendu */
	private static final class Entry {
		final String id;
		final String category;
		final String name;
		final HudModule module;
		final RenderEntry render;

		Entry(String id, String category, String name, HudModule module, RenderEntry render) {
			this.id = id;
			this.category = category;
			this.name = name;
			this.module = module;
			this.render = render;
		}
	}

	/** Sélecteur de couleur ouvert : on garde la teinte à part pour ne pas la perdre sur les gris */
	private static final class Picker {
		final String title;
		final ColorSetter set;
		final boolean alpha;
		final int initial;
		float h;
		float s;
		float v;
		int a;

		Picker(String title, ColorGetter get, ColorSetter set, boolean alpha) {
			this.title = title;
			this.set = set;
			this.alpha = alpha;
			this.initial = get.get();
			load(initial);
		}

		void load(int argb) {
			float[] hsv = Colors.rgbToHsv(argb);
			if (hsv[1] > 0) h = hsv[0];
			s = hsv[1];
			v = hsv[2];
			a = alpha ? (argb >>> 24) : 0xFF;
		}

		int argb() {
			return (a << 24) | Colors.hsvToRgb(h, s, v);
		}

		void apply() {
			set.set(argb());
		}
	}

	public HudMenuScreen(Screen parent) {
		super(parent);
	}

	/** Ouvre directement les réglages d'un module (clic droit dans l'éditeur de disposition) */
	public HudMenuScreen(Screen parent, HudModule module) {
		this(parent);
		this.editing = module;
		this.tab = module.category();
	}

	/** Ouvre le menu sur une catégorie (auto-test) */
	public HudMenuScreen category(String id) {
		tab = id;
		return this;
	}

	public Screen parentScreen() {
		return parent;
	}

	private ModuleSettings settings(HudModule m) {
		return AloriaHud.config().get(m);
	}

	public static int categoryColor(String category) {
		switch (category) {
			case "info": return Theme.CAT_INFO;
			case "pvp": return Theme.CAT_PVP;
			case "render": return Theme.CAT_RENDER;
			case "packs": return Theme.CAT_PACKS;
			case "game": return Theme.CAT_GAME;
			case "general": return Theme.UI_MUTED;
			default: return Theme.CAT_ALL;
		}
	}

	private int winW() {
		return Math.min(600, width - 20);
	}

	private int winH() {
		return Math.min(310, height - 24);
	}

	private int winX() {
		return (width - winW()) / 2;
	}

	private int winY() {
		return (height - winH()) / 2;
	}

	/** Barre latérale : assez large pour le plus long nom de catégorie (la police du jeu est plus large) */
	private int sideW() {
		int widest = 0;
		for (String[] entry : SIDE) widest = Math.max(widest, w(Tr.tr(entry[1])));
		return Math.max(winW() < 440 ? 96 : 116, Math.min(140, 29 + widest + 8));
	}

	private void selectCategory(String id) {
		if (tab.equals("packs") && !id.equals("packs")) applyPacks();
		tab = id;
		editing = null;
		scroll = 0;
	}

	@Override
	protected void draw(G g, int mouseX, int mouseY) {
		int x = winX();
		int y = winY();
		int w = winW();
		int h = winH();
		int side = sideW();
		int mx = picker != null ? -1 : mouseX;
		int my = picker != null ? -1 : mouseY;
		String current = editing != null ? editing.category() : tab;

		Draw.beach(g, x, y, w, h);
		Draw.smoothLeft(g, x, y, side, h, Draw.WINDOW_RADIUS, Theme.UI_SIDE, Theme.UI_SIDE_END);
		Draw.smoothOutline(g, x, y, w, h, Draw.WINDOW_RADIUS, true, Theme.UI_LINE);
		drawSide(g, mx, my, x, y, side, h, current);

		int cx = x + side;
		int cw = w - side;
		searchVisible = false;

		if (editing != null) drawSettings(g, mx, my, cx, y, cw, h, editing);
		else if (tab.equals("packs")) drawPacks(g, mx, my, cx, y, cw, h);
		else if (tab.equals("general")) {
			drawHeader(g, mx, my, cx, y, cw, false);
			drawGeneral(g, mx, my, cx, y + HEADER_H, cw);
		} else {
			drawHeader(g, mx, my, cx, y, cw, picker == null);
			drawGrid(g, mx, my, cx, y + HEADER_H, cw, h - HEADER_H);
		}
		if (!searchVisible && search != null) search.setFocused(false);

		Picker open = picker;
		if (open != null) Gfx.above(g, 400, () -> drawPicker(g, mouseX, mouseY, x, y, w, h, open));
	}

	private void closeAll() {
		client.setScreen(parent);
	}

	// ---------------------------------------------------------------- barre latérale

	private int count(String id) {
		switch (id) {
			case "all": return AloriaHud.modules().size() + RENDER.size();
			case "render": return RENDER.size();
			case "packs": return ModrinthPack.ALL.size();
			case "general": return -1;
			default:
				int n = 0;
				for (HudModule m : AloriaHud.modules()) if (m.category().equals(id)) n++;
				return n;
		}
	}

	private void drawSide(G g, int mouseX, int mouseY, int x, int y, int w, int h, String current) {
		Draw.icon(g, Icon.LOGO, x + 15.5f, y + 15, Theme.LAGOON);
		text(g, bold("Aloria HUD"), x + 26, y + 12, Theme.WHITE, false);

		int ey = y + 30;
		for (String[] entry : SIDE) {
			final String id = entry[0];
			if (id.equals("packs")) {
				Draw.line(g, x + 10, ey + 3, x + w - 10, Theme.UI_LINE);
				ey += 7;
			}
			boolean active = id.equals(current);
			float hover = animate("tab:" + id, hovered(mouseX, mouseY, x + 6, ey, w - 12, 18));
			float light = active ? 0x2E : 0x14 * hover;
			if (light > 0) Draw.smooth(g, x + 6, ey, w - 12, 18, BUTTON_RADIUS, Theme.withAlpha(Theme.WHITE, Math.round(light)));
			Draw.icon(g, Icon.valueOf(id.toUpperCase(Locale.ROOT)), x + 18, ey + 9, categoryColor(id));
			String name = Tr.tr(entry[1]);
			text(g, name, x + 29, ey + 5, active ? Theme.WHITE : Theme.UI_TEXT, false);
			int n = count(id);
			String num = String.valueOf(n);
			if (n >= 0 && x + 29 + w(name) + 4 + smallW(num) < x + w - 14) {
				small(g, num, x + w - 14 - smallW(num), ey + 5, Theme.UI_MUTED);
			}
			onClick("tab:" + id, x + 6, ey, w - 12, 18, () -> selectCategory(id));
			ey += 19;
		}

		button(g, mouseX, mouseY, x + 8, y + h - 26, w - 16, 18, Tr.tr("menu.layout"), true, () -> client.setScreen(new HudLayoutScreen(this)));
	}

	/** Le champ de recherche est dessiné sur cette image (sinon il perd le clavier) */
	private boolean searchVisible;

	/** Titre de la page, recherche et fermeture */
	private void drawHeader(G g, int mouseX, int mouseY, int x, int y, int w, boolean withSearch) {
		String title = pageTitle();
		text(g, title, x + PAD, y + 13, Theme.UI_TITLE, false);
		button(g, mouseX, mouseY, x + w - PAD + 1 - 16, y + 8, 16, 16, "✕", false, this::closeAll);

		if (!withSearch) return;
		int sw = Math.min(130, w - PAD * 2 - 16 - 6 - w(title) - 12);
		int sx = x + w - PAD + 1 - 16 - 6 - sw;
		if (sw < 50) return;
		// Largeur fixée à la création en 1.8.9 : champ refait si la fenêtre change de taille
		if (search == null || searchW != sw - 30) {
			boolean wasFocused = search != null && search.isFocused();
			searchW = sw - 30;
			search = new TextFieldWidget(1, textRenderer, 0, 0, searchW, 10);
			search.setFocused(wasFocused);
			search.setHasBorder(false);
			search.setMaxLength(32);
			search.setEditableColor(Theme.UI_TEXT);
			search.setText(query);
		}
		searchVisible = true;
		boolean focused = search.isFocused();
		float hover = animate("search", focused || hovered(mouseX, mouseY, sx, y + 8, sw, 16));
		Draw.smooth(g, sx, y + 8, sw, 16, 8, Theme.UI_CARD);
		Draw.smoothOutline(g, sx, y + 8, sw, 16, 8, true, Theme.mix(Theme.UI_LINE, Theme.UI_LINE_HOVER, hover));
		Draw.icon(g, Icon.SEARCH, sx + 12, y + 16, Theme.UI_MUTED);
		search.x = sx + 22;
		search.y = y + 12;
		if (query.isEmpty() && !focused) text(g, Tr.tr("menu.search"), sx + 22, y + 12, Theme.UI_MUTED, false);
		else if (Gfx.opacity > 0.05f) search.render();
	}

	private String pageTitle() {
		return bold(Tr.tr(tab.equals("packs") ? "menu.tab.packs" : sideKey(tab)));
	}

	private static String sideKey(String id) {
		for (String[] entry : SIDE) {
			if (entry[0].equals(id)) return entry[1];
		}
		return "menu.tab.all";
	}

	// ---------------------------------------------------------------- grille des modules

	private List<Entry> entries(String category) {
		List<Entry> list = new ArrayList<>();
		String q = query.trim().toLowerCase(Locale.ROOT);
		if (!category.equals("render")) {
			for (HudModule m : AloriaHud.modules()) {
				if (m.category().equals(category) && m.name().toLowerCase(Locale.ROOT).contains(q)) {
					list.add(new Entry(m.id(), category, m.name(), m, null));
				}
			}
		} else {
			for (RenderEntry r : RENDER) {
				String name = Tr.tr(r.nameKey);
				if (name.toLowerCase(Locale.ROOT).contains(q)) list.add(new Entry(r.id, "render", name, null, r));
			}
		}
		return list;
	}

	private void drawGrid(G g, int mouseX, int mouseY, int x, int y, int w, int h) {
		int top = y;
		int bottom = y + h - 8;
		int inner = w - PAD * 2;
		int columns = inner >= 400 ? 4 : inner >= 280 ? 3 : 2;
		int cardW = (inner - GAP * (columns - 1)) / columns;
		boolean grouped = tab.equals("all") || !query.trim().isEmpty();
		String[] groups = grouped ? GROUPS : new String[] {tab};

		g.enableScissor(x, top, x + w - 1, bottom);
		clip(top, bottom);
		int cy = top - scroll;
		boolean any = false;
		boolean inView = mouseY >= top && mouseY < bottom;
		for (String group : groups) {
			List<Entry> list = entries(group);
			if (list.isEmpty()) continue;
			any = true;
			if (grouped) {
				int color = categoryColor(group);
				String label = Tr.tr(sideKey(group));
				text(g, label, x + PAD + 1, cy + 1, color, false);
				Draw.line(g, x + PAD + w(label) + 8, cy + 5, x + w - PAD, Theme.withAlpha(Theme.LAGOON, 0x66));
				cy += 14;
			}
			for (int i = 0; i < list.size(); i++) {
				int ex = x + PAD + (i % columns) * (cardW + GAP);
				int ey = cy + (i / columns) * (CARD_H + GAP);
				if (ey + CARD_H >= top && ey <= bottom) drawCard(g, mouseX, mouseY, ex, ey, cardW, list.get(i), inView);
			}
			cy += ((list.size() + columns - 1) / columns) * (CARD_H + GAP) + 6;
		}
		if (!any) centered(g, Tr.tr("menu.noResult"), x + w / 2, top + 30, Theme.UI_MUTED);
		unclip();
		g.disableScissor();

		gridContent = cy + scroll - top;
		gridView = bottom - top;
		scroll = Draw.clamp(scroll, 0, Math.max(0, gridContent - gridView));
		scrollbar(g, x + w - 7, top, gridView, gridContent, scroll);
	}

	private void drawCard(G g, int mouseX, int mouseY, int x, int y, int w, Entry e, boolean inView) {
		HudModule module = e.module;
		RenderEntry render = e.render;
		ModuleSettings s = module != null ? settings(module) : null;
		boolean toggleable = module != null || render.toggle != null;
		boolean on = module != null ? s.enabled : render.on == null || render.on.get();
		float hover = animate("gear:" + e.id, inView && hovered(mouseX, mouseY, x, y, w, CARD_H));

		Draw.smooth(g, x, y, w, CARD_H, CARD_RADIUS, Theme.mix(Theme.UI_TILE, Theme.UI_CARD_HOVER, hover));
		Draw.smoothOutline(g, x, y, w, CARD_H, CARD_RADIUS, true, Theme.mix(Theme.UI_LINE, Theme.UI_LINE_HOVER, hover));
		String name = e.name;
		while (name.length() > 1 && w(name) > w - 14) name = name.substring(0, name.length() - 2) + "…";
		text(g, name, x + 7, y + 6, on ? Theme.WHITE : Theme.UI_MUTED, false);

		// Aperçu : le vrai module réduit, ou l'explication d'un module de rendu
		int px = x + 5;
		int py = y + 19;
		int pw = w - 10;
		int ph = CARD_H - 19 - 21;
		Draw.smooth(g, px, py, pw, ph, BUTTON_RADIUS, Theme.UI_HOLLOW);
		if (module != null) {
			// Fondu d'ouverture : les icônes du jeu ne s'atténuent pas, l'aperçu n'arrive que vers la fin
			if (Gfx.opacity > 0.6f) drawPreview(g, module, s, px + 3, py + 2, pw - 6, ph - 4);
		} else {
			List<String> lines = wrap(Tr.tr(render.hintKey), pw - 8, 3, this::smallW);
			int ly = py + (ph - lines.size() * 10) / 2 + 1;
			for (String line : lines) {
				small(g, line, px + (pw - smallW(line)) / 2, ly, Theme.UI_MUTED);
				ly += 10;
			}
		}
		if (!on) Gfx.above(g, 250, () -> Draw.smooth(g, px, py, pw, ph, BUTTON_RADIUS, 0x8C081827));

		// Clic sur la carte : réglages (ou interrupteur pour un module de rendu sans réglages)
		Runnable open;
		if (module != null) open = () -> {
			editing = module;
			optionsScroll = 0;
		};
		else if (render.section != null) open = () -> client.setScreen(new VisualScreen(this, render.section));
		else open = render.toggle;
		onClick("gear:" + e.id, x, y, w, CARD_H, open);

		int by = y + CARD_H - 16;
		if (toggleable) {
			String state = Tr.tr(on ? "menu.enabled" : "menu.disabled");
			small(g, state, x + 7, by + 1, Theme.UI_MUTED);
			Runnable flip = module != null ? () -> s.enabled = !s.enabled : render.toggle;
			toggle("toggle:" + e.id, g, x + w - 6 - 24, by - 1, on, flip);
		} else {
			String adjust = Tr.tr("menu.adjust");
			String always = Tr.tr("menu.alwaysOn");
			if (smallW(always) + smallW(adjust) + 22 <= w) small(g, always, x + 7, by + 1, Theme.UI_MUTED);
			small(g, adjust, x + w - 7 - smallW(adjust), by + 1, Theme.UI_TITLE);
		}
	}

	private void drawPreview(G g, HudModule module, ModuleSettings s, int x, int y, int w, int h) {
		int mw = module.width(client, g, s, true);
		int mh = module.height(client, g, s, true);
		float scale = Math.min(1.2f, Math.min((float) w / mw, (float) h / mh));
		g.push();
		g.translate(x + (w - mw * scale) / 2f, y + (h - mh * scale) / 2f);
		g.scale(scale);
		module.draw(g, client, s, true);
		g.pop();
	}

	/** Coupe un texte en lignes d'au plus maxW pixels ; « … » si tout ne tient pas */
	private List<String> wrap(String text, int maxW, int maxLines) {
		return wrap(text, maxW, maxLines, this::w);
	}

	private static List<String> wrap(String text, int maxW, int maxLines, java.util.function.ToIntFunction<String> width) {
		List<String> lines = new ArrayList<>();
		String current = "";
		for (String word : text.split(" ")) {
			String next = current.isEmpty() ? word : current + " " + word;
			if (current.isEmpty() || width.applyAsInt(next) <= maxW) current = next;
			else {
				lines.add(current);
				current = word;
			}
		}
		if (!current.isEmpty()) lines.add(current);
		if (lines.size() > maxLines) {
			lines = new ArrayList<>(lines.subList(0, maxLines));
			String last = lines.get(maxLines - 1);
			while (last.length() > 1 && width.applyAsInt(last + "…") > maxW) last = last.substring(0, last.length() - 1);
			lines.set(maxLines - 1, last + "…");
		}
		return lines;
	}

	// ---------------------------------------------------------------- packs de ressources

	/** État voulu d'un pack : coché ou non (pendant un téléchargement, il compte comme coché) */
	private boolean wantedOf(ModrinthPack pack) {
		if (pack.status() == ModrinthPack.Status.DOWNLOADING) return true;
		Boolean on = wanted.get(pack);
		return on != null ? on : pack.active();
	}

	private int pendingPacks() {
		int n = 0;
		for (ModrinthPack pack : ModrinthPack.ALL) {
			if (pack.status() != ModrinthPack.Status.DOWNLOADING && wantedOf(pack) != pack.active()) n++;
		}
		return n;
	}

	/** Applique les packs cochés : un seul rechargement des ressources du jeu */
	private void applyPacks() {
		if (pendingPacks() > 0) ModrinthPack.applyAll(new LinkedHashMap<>(wanted));
		wanted.clear();
	}

	private void drawPacks(G g, int mouseX, int mouseY, int x, int y, int w, int h) {
		drawHeader(g, mouseX, mouseY, x, y, w, false);
		String sub = Tr.tr("menu.packs.hint");
		int titleEnd = x + PAD + w(pageTitle()) + 8;
		if (titleEnd + smallW(sub) < x + w - PAD - 24) small(g, sub, titleEnd, y + 13, Theme.UI_MUTED);

		// Liste qui défile si tous les packs ne tiennent pas
		int rw = w - PAD * 2;
		int listTop = y + HEADER_H;
		int listBottom = y + h - PAD - 24 - 6;
		gridContent = ModrinthPack.ALL.size() * (40 + GAP) - GAP;
		gridView = listBottom - listTop;
		scroll = Draw.clamp(scroll, 0, Math.max(0, gridContent - gridView));
		boolean inView = mouseY >= listTop && mouseY < listBottom;
		g.enableScissor(x, listTop, x + w - 1, listBottom);
		clip(listTop, listBottom);
		int ry = listTop - scroll;
		for (ModrinthPack pack : ModrinthPack.ALL) {
			if (ry + 40 >= listTop && ry <= listBottom) drawPackRow(g, inView ? mouseX : -1, inView ? mouseY : -1, x + PAD, ry, rw, pack);
			ry += 40 + GAP;
		}
		unclip();
		g.disableScissor();
		scrollbar(g, x + w - 7, listTop, gridView, gridContent, scroll);

		int n = pendingPacks();
		int bh = 24;
		int bx = x + PAD;
		int by = y + h - PAD - bh;
		boolean downloading = false;
		for (ModrinthPack p : ModrinthPack.ALL) if (p.status() == ModrinthPack.Status.DOWNLOADING) downloading = true;
		round(g, bx, by, rw, bh, n > 0 ? Theme.mix(Theme.UI_INSET, Theme.CAT_PACKS, 0.1f) : Theme.UI_INSET);
		roundOutline(g, bx, by, rw, bh, n > 0 ? Theme.withAlpha(Theme.CAT_PACKS, 0x80) : Theme.UI_LINE);
		String status = n > 0 ? Tr.tr(n == 1 ? "menu.packs.pendingOne" : "menu.packs.pending", n)
			: Tr.tr(downloading ? "visual.redstone.downloading" : "menu.packs.upToDate");
		String apply = Tr.tr("menu.packs.apply");
		int aw = w(apply) + 16;
		int room = rw - 16 - (n > 0 ? aw + 8 : 0);
		text(g, wrap(status, room, 1).get(0), bx + 8, by + 8, n > 0 ? Theme.UI_TEXT : Theme.UI_MUTED, false);
		if (n > 0) buttonWithId("packs:apply", g, mouseX, mouseY, bx + rw - aw - 4, by + 3, aw, 18, apply, true, this::applyPacks);
	}

	private void drawPackRow(G g, int mouseX, int mouseY, int x, int y, int w, final ModrinthPack pack) {
		final boolean on = wantedOf(pack);
		boolean changed = pack.status() != ModrinthPack.Status.DOWNLOADING && on != pack.active();
		boolean hover = hovered(mouseX, mouseY, x, y, w, 40);
		round(g, x, y, w, 40, hover ? Theme.UI_CARD_HOVER : Theme.UI_CARD);
		roundOutline(g, x, y, w, 40, changed ? Theme.withAlpha(Theme.CAT_PACKS, 0xA0) : Theme.UI_LINE);

		// Image du pack : la sienne, ou composée des textures du jeu pour ceux d'Aloria (petits carrés en attendant)
		int tx = x + 7;
		int ty = y + 8;
		if (!fr.alykell.aloria.hud.PackIcons.draw(g, pack, tx, ty, 24)) for (int i = 0; i < 4; i++) {
			for (int j = 0; j < 4; j++) {
				float t = ((i * 7 + j * 3 + i * j) % 5) / 5f;
				g.fill(tx + i * 6, ty + j * 6, tx + i * 6 + 6, ty + j * 6 + 6, Theme.mix(Theme.mix(pack.color, 0xFF000000, 0.45f), pack.color, t));
			}
		}

		int textX = tx + 24 + 9;
		int textW = w - (textX - x) - 30;
		String title = Tr.tr("visual." + pack.id);
		while (title.length() > 1 && w(bold(title)) > textW) title = title.substring(0, title.length() - 2) + "…";
		text(g, bold(title), textX, y + 7, Theme.WHITE, false);
		// Petite mention pour les packs faits par Aloria
		String tag = Tr.tr("menu.packs.aloria");
		int tagX = textX + w(bold(title)) + 8;
		if (pack.aloria() && tagX + w(tag) <= textX + textW) text(g, tag, tagX, y + 7, Theme.withAlpha(Theme.CAT_PACKS, 0xC0), false);
		String hint;
		int hintColor = Theme.UI_MUTED;
		switch (pack.status()) {
			case DOWNLOADING:
				hint = Tr.tr("visual.redstone.downloading");
				hintColor = Theme.CAT_PACKS;
				break;
			case FAILED:
				hint = Tr.tr("visual.redstone.failed");
				hintColor = Theme.CORAL;
				break;
			case UNAVAILABLE:
				hint = Tr.tr("visual.redstone.unavailable");
				break;
			default:
				hint = Tr.tr("visual." + pack.id + "Hint");
		}
		int ly = y + 19;
		for (String line : wrap(hint, textW, 2)) {
			text(g, line, textX, ly, hintColor, false);
			ly += 10;
		}

		// Case à cocher : rien n'est rechargé avant « Appliquer » ou la sortie de la page
		int cx = x + w - 20;
		int cy = y + 14;
		if (on) {
			round(g, cx, cy, 12, 12, Theme.CAT_PACKS);
			for (int i = 0; i < 3; i++) g.fill(cx + 3 + i, cy + 6 + i, cx + 5 + i, cy + 7 + i, ON_ACCENT);
			for (int i = 0; i < 5; i++) g.fill(cx + 5 + i, cy + 8 - i, cx + 7 + i, cy + 9 - i, ON_ACCENT);
		} else {
			round(g, cx, cy, 12, 12, Theme.UI_INSET);
			roundOutline(g, cx, cy, 12, 12, hover ? Theme.CAT_PACKS : Theme.UI_TRACK);
		}
		if (pack.status() != ModrinthPack.Status.DOWNLOADING) {
			onClick("pack:" + pack.id, x, y, w, 40, () -> wanted.put(pack, !on));
		}
	}

	// ---------------------------------------------------------------- réglages globaux

	private void drawGeneral(G g, int mouseX, int mouseY, int x, int y, int w) {
		final GlobalSettings global = AloriaHud.config().global();
		int ox = x + PAD + 2;
		int oy = y + 4;

		text(g, bold(Tr.tr("general.allModules")), ox, oy, Theme.WHITE, false);
		oy += 16;
		String same = Tr.tr("general.sameColor");
		toggle("sameTextColor", g, ox, oy + 2, global.sameTextColor, () -> global.sameTextColor = !global.sameTextColor);
		text(g, same, ox + 32, oy + 4, Theme.UI_TEXT, false);
		swatch(g, mouseX, mouseY, "pick:global-text", ox + 40 + w(same), oy, global.textColor,
			() -> openPicker(new Picker(Tr.tr("picker.sharedText"), () -> global.textColor, c -> global.textColor = c, false)));
		oy += 20;
		text(g, Tr.tr("general.ownHintShort"), ox, oy, Theme.UI_MUTED, false);
		oy += 16;

		// Réglages des versions récentes, ajoutés à la 1.8.9 (synchronisés avec le launcher via options.txt)
		text(g, bold(Tr.tr("general.game")), ox, oy, Theme.WHITE, false);
		oy += 14;
		// Interrupteurs alignés en colonnes (marge large : la police mesure un peu court certains signes)
		String rawInput = Tr.tr("game.rawInput"), toggleSprint = Tr.tr("game.toggleSprint"), toggleCrouch = Tr.tr("game.toggleCrouch");
		int labels = Math.max(w(rawInput), w(toggleCrouch)) + 20;
		int col2 = ox + labels + 40;
		int labels2 = w(toggleSprint) + 20;
		gameToggle(g, "rawMouseInput", rawInput, ox, labels, oy, LegacyOptions.rawMouseInput, () -> LegacyOptions.rawMouseInput = !LegacyOptions.rawMouseInput);
		gameToggle(g, "toggleSprint", toggleSprint, col2, labels2, oy, LegacyOptions.toggleSprint, () -> LegacyOptions.toggleSprint = !LegacyOptions.toggleSprint);
		oy += 16;
		gameToggle(g, "toggleCrouch", toggleCrouch, ox, labels, oy, LegacyOptions.toggleCrouch, () -> LegacyOptions.toggleCrouch = !LegacyOptions.toggleCrouch);
		oy += 16;
		text(g, Tr.tr("game.fovEffects"), ox, oy + 2, Theme.UI_TEXT, false);
		int sx = ox + labels;
		slider(g, mouseX, mouseY, "fovEffectScale", sx, oy, 120, LegacyOptions.fovEffectScale, t -> {
			LegacyOptions.fovEffectScale = Math.round(t * 20) / 20f;
			optionsChanged = true;
		});
		int percent = Math.round(LegacyOptions.fovEffectScale * 100);
		text(g, percent == 0 ? Tr.tr("menu.disabled") : Tr.tr("visual.percent", percent), sx + 128, oy + 2, accent, false);
	}

	/** Les réglages du jeu sont écrits dans options.txt à la fermeture du menu */
	private boolean optionsChanged;

	private void gameToggle(G g, String id, String label, int x, int labelWidth, int y, boolean on, final Runnable flip) {
		text(g, label, x, y + 2, Theme.UI_TEXT, false);
		toggle(id, g, x + labelWidth, y, on, () -> {
			flip.run();
			optionsChanged = true;
		});
	}

	// ---------------------------------------------------------------- réglages d'un module

	private void drawSettings(G g, int mouseX, int mouseY, int x, int y, int w, int h, HudModule module) {
		ModuleSettings s = settings(module);
		int backW = backButton(g, mouseX, mouseY, x + PAD, y + 8, () -> editing = null);
		title(g, module.name(), x + PAD + backW + 8, y + 12);
		toggle("enabled", g, x + w - PAD - 24, y + 10, s.enabled, () -> s.enabled = !s.enabled);
		String state = Tr.tr(s.enabled ? "menu.enabled" : "menu.disabled");
		int stateX = x + w - PAD - 29 - smallW(state);
		small(g, state, stateX, y + 13, Theme.UI_MUTED);
		String reset = Tr.tr("menu.reset");
		int resetW = w(reset) + 16;
		button(g, mouseX, mouseY, stateX - 10 - resetW, y + 8, resetW, 16, reset, false, () -> AloriaHud.config().reset(module));

		// Aperçu à gauche, réglages à droite : deux cartes
		int top = y + 34;
		int bottom = y + h - PAD;
		int previewW = (w - PAD * 2 - 5) / 3;
		card(g, x + PAD, top, previewW, bottom - top);
		int pickerH = module.placeable() && module.fixedAnchor() == null ? 47 : 0;
		drawPreview(g, module, s, x + PAD + 8, top + 8, previewW - 16, bottom - top - 24 - pickerH);
		String hint = module.hint();
		if (hint != null) {
			// En petit, sur deux lignes au plus
			List<String> lines = wrap(hint, previewW - 12, 2, this::smallW);
			for (int i = 0; i < lines.size(); i++) {
				String line = lines.get(i);
				small(g, line, x + PAD + (previewW - smallW(line)) / 2, bottom - pickerH - 8 - (lines.size() - i) * 9, Theme.UI_MUTED);
			}
		}
		if (pickerH > 0) drawAnchorPicker(g, mouseX, mouseY, x + PAD + 8, bottom - pickerH, previewW - 16, module, s);

		// Options à droite, une ligne par réglage, qui défilent si la fenêtre est petite
		int cardX = x + PAD + previewW + 5;
		int cardW = x + w - PAD - cardX;
		card(g, cardX, top, cardW, bottom - top);
		int view = bottom - top - 2;
		// Hauteur des lignes : 4 px au-dessus de la première, le bouton du bas fait 16 px, 4 px en dessous
		int content = optionRows() * ROW_H + 1;
		boolean scrolls = content > view;
		int ox = cardX + 6;
		int ow = cardW - 12 - (scrolls ? 6 : 0);
		int cx = ox + 58;
		int cw = ow - 58;
		optionsScroll = Draw.clamp(optionsScroll, 0, Math.max(0, content - view));
		int oy = top + 4 - optionsScroll;

		g.enableScissor(cardX, top + 1, cardX + cardW, bottom - 1);
		clip(top + 1, bottom - 1);

		label(g, Tr.tr("edit.size"), ox, oy);
		slider(g, mouseX, mouseY, "slider", cx, oy, cw - 32, (s.scale - 0.5f) / 2.5f,
			t -> s.scale = Math.round((0.5 + t * 2.5) * 10) / 10f);
		text(g, String.format("%.1fx", s.scale), ox + ow - 26, oy + 2, Theme.LAGOON, false);
		oy += ROW_H;

		// Élément du jeu : seule la taille se règle ici, la place dans la disposition
		if (!module.styled()) {
			for (String line : wrap(Tr.tr("game.element.layoutHint"), ow, 3)) {
				text(g, line, ox, oy + 2, Theme.UI_MUTED, false);
				oy += 10;
			}
			unclip();
			g.disableScissor();
			return;
		}

		label(g, Tr.tr("edit.text"), ox, oy);
		final GlobalSettings global = AloriaHud.config().global();
		String shadow = Tr.tr("edit.shadow");
		int swatchEnd;
		if (global.sameTextColor && !s.ownStyle) {
			// Couleur commune à tous les modules : la changer ici la change partout
			swatchEnd = swatch(g, mouseX, mouseY, "pick:text", cx, oy - 2, global.textColor, ox + ow - 30,
				() -> openPicker(new Picker(Tr.tr("picker.sharedText"), () -> global.textColor, c -> global.textColor = c, false)));
			String shared = Tr.tr("edit.shared");
			if (swatchEnd + 5 + w(shared) <= ox + ow - 36 - w(shadow)) text(g, shared, swatchEnd + 5, oy + 2, Theme.UI_MUTED, false);
		} else {
			swatchEnd = swatch(g, mouseX, mouseY, "pick:text", cx, oy - 2, s.color, ox + ow - 30,
				() -> openPicker(new Picker(Tr.tr("picker.text"), () -> s.color, c -> s.color = c, false)));
		}
		toggle("shadow", g, ox + ow - 24, oy, s.shadow, () -> s.shadow = !s.shadow);
		// « Ombre » seulement s'il reste la place (fenêtre étroite)
		if (ox + ow - 30 - w(shadow) >= swatchEnd + 4) text(g, shadow, ox + ow - 30 - w(shadow), oy + 2, Theme.UI_MUTED, false);
		oy += ROW_H;

		label(g, Tr.tr("edit.background"), ox, oy);
		swatch(g, mouseX, mouseY, "pick:bg", cx, oy - 2, 0xFF000000 | s.bgColor, ox + ow - 30,
			() -> openPicker(new Picker(Tr.tr("picker.background"), () -> 0xFF000000 | s.bgColor, c -> s.bgColor = c & 0xFFFFFF, false)));
		toggle("background", g, ox + ow - 24, oy, s.background, () -> s.background = !s.background);
		oy += ROW_H;

		label(g, Tr.tr("edit.opacity"), ox, oy);
		slider(g, mouseX, mouseY, "opacity", cx, oy, cw - 32, s.opacity / 100f, t -> s.opacity = (int) Math.round(t * 20) * 5);
		text(g, s.opacity + "%", ox + ow - 26, oy + 2, Theme.LAGOON, false);
		oy += ROW_H;

		label(g, Tr.tr("edit.border"), ox, oy);
		swatch(g, mouseX, mouseY, "pick:border", cx, oy - 2, s.borderColor, ox + ow - 66,
			() -> openPicker(new Picker(Tr.tr("picker.border"), () -> s.borderColor, c -> s.borderColor = c, true)));
		buttonWithId("border:-", g, mouseX, mouseY, ox + ow - 62, oy - 2, 16, 16, "-", false, () -> s.borderWidth = Math.max(0, s.borderWidth - 1));
		centered(g, s.borderWidth + " px", ox + ow - 31, oy + 2, Theme.LAGOON);
		buttonWithId("border:+", g, mouseX, mouseY, ox + ow - 16, oy - 2, 16, 16, "+", false, () -> s.borderWidth = Math.min(3, s.borderWidth + 1));
		oy += ROW_H;

		label(g, Tr.tr("edit.hideInChat"), ox, oy);
		toggle("hideInChat", g, ox + ow - 24, oy, s.hideInChat, () -> s.hideInChat = !s.hideInChat);
		oy += ROW_H;

		// Options propres au module
		for (ModuleOption option : moduleOptions(module)) {
			label(g, Tr.tr("edit." + option.key), ox, oy);
			toggle(option.key, g, ox + ow - 24, oy, option.get.test(s), () -> option.toggle.accept(s));
			oy += ROW_H;
		}

		label(g, Tr.tr("edit.ownStyle"), ox, oy);
		toggle("ownStyle", g, ox + ow - 24, oy, s.ownStyle, () -> s.ownStyle = !s.ownStyle);
		oy += ROW_H;

		boolean justApplied = System.currentTimeMillis() - appliedAt < 2000;
		buttonWithId("apply-all", g, mouseX, mouseY, ox, oy - 2, ow, 16,
			Tr.tr(justApplied ? "edit.applied" : "edit.applyAll"), false, () -> {
				for (HudModule m : AloriaHud.modules()) {
					ModuleSettings o = settings(m);
					if (m != module && o.ownStyle) continue;
					o.background = s.background;
					o.bgColor = s.bgColor;
					o.opacity = s.opacity;
					o.borderColor = s.borderColor;
					o.borderWidth = s.borderWidth;
				}
				appliedAt = System.currentTimeMillis();
			});

		unclip();
		g.disableScissor();

		// Barre de défilement quand tous les réglages ne tiennent pas
		scrollbar(g, cardX + cardW - 6, top + 4, view - 6, content, optionsScroll);
	}

	/** Carte de la page de réglages : rayon 7, contour fin */
	private static void card(G g, int x, int y, int w, int h) {
		Draw.smooth(g, x, y, w, h, 7, Theme.UI_TILE);
		Draw.smoothOutline(g, x, y, w, h, 7, true, Theme.UI_LINE);
	}

	/** Côté d'où le module s'agrandit : neuf points (le losange est celui choisi) et « Automatique » */
	private void drawAnchorPicker(G g, int mouseX, int mouseY, int x, int y, int w, HudModule module, ModuleSettings s) {
		Draw.line(g, x, y, x + w, Theme.UI_LINE);
		small(g, Tr.tr("edit.anchor"), x, y + 6, Theme.UI_MUTED);
		// Neuf points dans une petite case : le gros point bleu est celui choisi
		int gw = 22;
		int gh = 11;
		int gx = x + 7;
		int gy = y + 22;
		Draw.smooth(g, gx - 7, gy - 6, gw + 14, gh + 12, 4, Theme.UI_INSET);
		String active = s.effectiveAnchor();
		boolean auto = ModuleSettings.AUTO.equals(s.anchor);
		for (String a : ModuleSettings.ANCHORS) {
			float px = gx + ModuleSettings.fx(a) * gw;
			float py = gy + ModuleSettings.fy(a) * gh;
			boolean hover = hovered(mouseX, mouseY, Math.round(px) - 4, Math.round(py) - 4, 9, 9);
			if (a.equals(active)) Draw.dot(g, px, py, 6, Theme.LAGOON);
			else Draw.dot(g, px, py, hover ? 4 : 3, hover ? Theme.LAGOON : Theme.UI_MUTED);
			onClick("anchor:" + a, Math.round(px) - 4, Math.round(py) - 4, 9, 9, () -> setAnchor(g, module, s, a));
		}
		String autoLabel = Tr.tr("layout.autoShort");
		int aw = Math.min(w - gw - 18, w(autoLabel) + 20);
		buttonWithId("anchor:auto", g, mouseX, mouseY, x + w - aw, gy - 3, aw, 17, autoLabel, auto, () -> setAnchor(g, module, s, ModuleSettings.AUTO));
	}

	/** Change le point d'ancrage sans déplacer le module à l'écran */
	private void setAnchor(G g, HudModule module, ModuleSettings s, String anchor) {
		fr.alykell.aloria.hud.HudRenderer.Bounds b = fr.alykell.aloria.hud.HudRenderer.bounds(client, g, module, s, width, height, false);
		s.setAnchor(anchor, b.x, b.y, b.width, b.height, width, height);
	}

	private void label(G g, String label, int x, int y) {
		text(g, label, x, y + 2, Theme.UI_TEXT, false);
	}

	/** Pastille de couleur + code hexadécimal ; un clic ouvre le sélecteur. Renvoie sa fin. */
	private int swatch(G g, int mouseX, int mouseY, String id, int x, int y, int argb, Runnable open) {
		return swatch(g, mouseX, mouseY, id, x, y, argb, Integer.MAX_VALUE, open);
	}

	/** Sans le code si la pastille dépasserait limit (fenêtre étroite) */
	private int swatch(G g, int mouseX, int mouseY, String id, int x, int y, int argb, int limit, Runnable open) {
		boolean code = x + 18 + 6 + w("#FFFFFF") + 8 <= limit;
		int w = code ? 18 + 6 + w("#FFFFFF") + 8 : 24;
		float hover = animate(id, hovered(mouseX, mouseY, x, y, w, 16));
		Draw.smooth(g, x, y, w, 16, BUTTON_RADIUS, Theme.mix(Theme.UI_CARD, Theme.UI_CARD_HOVER, hover));
		Draw.smoothOutline(g, x, y, w, 16, BUTTON_RADIUS, true, Theme.mix(Theme.UI_LINE, Theme.UI_LINE_HOVER, hover));
		if ((argb >>> 24) < 0xFF) checker(g, x + 4, y + 4, 16, 8);
		Draw.smooth(g, x + 3, y + 3, 18, 10, 3, argb);
		if (code) text(g, Colors.hex(argb), x + 26, y + 4, Theme.UI_TEXT, false);
		onClick(id, x, y, w, 16, open);
		return x + w;
	}

	/** Damier gris, pour voir la transparence d'une couleur */
	private static void checker(G g, int x, int y, int w, int h) {
		for (int i = 0; i < w; i += 3) {
			for (int j = 0; j < h; j += 3) {
				g.fill(x + i, y + j, Math.min(x + w, x + i + 3), Math.min(y + h, y + j + 3), ((i + j) / 3) % 2 == 0 ? 0xFF9A9A9A : 0xFFD0D0D0);
			}
		}
	}

	// ---------------------------------------------------------------- sélecteur de couleur

	private void drawPicker(G g, int mouseX, int mouseY, int wx, int wy, int ww, int wh, final Picker p) {
		onClick("picker:close", 0, 0, width, height, this::closePicker);
		round(g, wx, wy, ww, wh, 0x90000000);

		int sw = 120;
		int sh = 70;
		int pw = sw + 20 + 46;
		int ph = 22 + sh + 6 + 8 + 8 + (p.alpha ? 12 : 0) + 20 + 22;
		int px = wx + (ww - pw) / 2;
		int py = wy + (wh - ph) / 2;
		Draw.smooth(g, px, py, pw, ph, 9, 0xF8102436);
		Draw.smoothOutline(g, px, py, pw, ph, 9, true, Theme.withAlpha(Theme.LAGOON, 0x99));
		onClick("picker:panel", px, py, pw, ph, () -> {
		});
		text(g, p.title, px + 10, py + 8, Theme.UI_TITLE, false);

		// Carré saturation (horizontal) × luminosité (vertical), coins arrondis
		int sx = px + 10;
		int sy = py + 22;
		Draw.roundedStrip(g, sx, sy, sw, sh, 4, t -> new int[] {0xFF000000 | Colors.hsvToRgb(p.h, t, 1f), 0xFF000000});
		float cx = sx + p.s * (sw - 1);
		float cy = sy + (1 - p.v) * (sh - 1);
		Draw.smoothOutline(g, cx - 3.5f, cy - 3.5f, 7, 7, 3.5f, false, 0xFFFFFFFF);
		onDrag("picker:sv", sx, sy, sw, sh, (fx, fy) -> {
			p.s = fx;
			p.v = 1 - fy;
			p.apply();
			syncHex();
		});

		int hy = sy + sh + 6;
		Draw.roundedStrip(g, sx, hy, sw, 8, 4, t -> {
			int c = 0xFF000000 | Colors.hsvToRgb(t, 1f, 1f);
			return new int[] {c, c};
		});
		float hx = sx + p.h * (sw - 1);
		Draw.smooth(g, hx - 2, hy - 2, 4, 12, 2, 0xFFFFFFFF);
		onDrag("picker:hue", sx, hy - 2, sw, 12, (fx, fy) -> {
			p.h = fx;
			p.apply();
			syncHex();
		});

		int by = hy + 16;
		if (p.alpha) {
			int rgb = 0xFF000000 | Colors.hsvToRgb(p.h, p.s, p.v);
			// Rayures grises sous la couleur (mélangées ici pour garder les bouts arrondis)
			Draw.roundedStrip(g, sx, by, sw, 6, 3, t -> {
				int i = Math.round(t * (sw - 1));
				int c = Theme.mix((i / 3) % 2 == 0 ? 0xFF9A9A9A : 0xFFD0D0D0, rgb, t);
				return new int[] {c, c};
			});
			float ax = sx + p.a / 255f * (sw - 1);
			Draw.smooth(g, ax - 2, by - 2, 4, 10, 2, 0xFFFFFFFF);
			onDrag("picker:alpha", sx, by - 2, sw, 10, (fx, fy) -> {
				p.a = Math.round(fx * 255);
				p.apply();
			});
			by += 12;
		}

		int rx = sx + sw + 10;
		for (int i = 0; i < Theme.PALETTE.length; i++) {
			final int c = Theme.PALETTE[i];
			int x0 = rx + (i % 2) * 18;
			int y0 = sy + (i / 2) * 18;
			Draw.smooth(g, x0, y0, 14, 14, 4, c);
			if ((p.argb() & 0xFFFFFF) == (c & 0xFFFFFF)) Draw.smoothOutline(g, x0 - 2, y0 - 2, 18, 18, 5, false, 0xFFFFFFFF);
			onClick("preset:" + i, x0, y0, 14, 14, () -> {
				p.load((p.a << 24) | (c & 0xFFFFFF));
				p.apply();
				syncHex();
			});
		}

		String recentLabel = Tr.tr("picker.recent");
		small(g, recentLabel, sx, by + 3, Theme.UI_MUTED);
		int rcx = sx + smallW(recentLabel) + 8;
		List<Integer> recent = AloriaHud.config().global().recentColors;
		if (recent == null || recent.isEmpty()) text(g, Tr.tr("picker.none"), rcx, by + 3, 0x80FFFFFF, false);
		else {
			for (int i = 0; i < recent.size(); i++) {
				final int c = recent.get(i);
				int x0 = rcx + i * 16;
				if ((c >>> 24) < 0xFF) checker(g, x0 + 1, by + 2, 10, 10);
				Draw.smooth(g, x0, by + 1, 12, 12, 3, c);
				onClick("recent:" + i, x0, by + 1, 12, 12, () -> {
					p.load(p.alpha ? c : 0xFF000000 | c);
					p.apply();
					syncHex();
				});
			}
		}
		by += 20;

		// Champ : pastille de la couleur, « # » et le code à taper
		int fw = 24 + w("#") + w("FFFFFF") + 10;
		boolean focused = hexBox != null && hexBox.isFocused();
		Draw.smooth(g, sx, by - 2, fw, 16, BUTTON_RADIUS, Theme.UI_INSET);
		Draw.smoothOutline(g, sx, by - 2, fw, 16, BUTTON_RADIUS, true, focused ? Theme.LAGOON : Theme.UI_LINE);
		if ((p.argb() >>> 24) < 0xFF) checker(g, sx + 4, by + 1, 14, 10);
		Draw.smooth(g, sx + 3, by + 1, 16, 10, 3, p.argb());
		text(g, "#", sx + 23, by + 2, Theme.UI_TEXT, false);
		if (hexBox != null) {
			hexBox.x = sx + 23 + w("#");
			hexBox.y = by + 2;
			if (Gfx.opacity > 0.05f) hexBox.render();
		}
		if (p.alpha) text(g, Math.round(p.a / 2.55f) + " %", sx + fw + 6, by + 2, Theme.UI_TEXT, false);
		button(g, mouseX, mouseY, px + pw - 46, by - 2, 36, 16, "OK", true, this::closePicker);
	}

	private void openPicker(Picker p) {
		picker = p;
		hexBox = new TextFieldWidget(0, textRenderer, 0, 0, 44, 10);
		hexBox.setHasBorder(false);
		hexBox.setMaxLength(6);
		hexBox.setEditableColor(Theme.WHITE);
		hexBox.setFocused(true);
		syncHex();
	}

	/** Pour l'auto-test : le champ du code couleur du sélecteur ouvert */
	public TextFieldWidget hexBoxForTest() {
		return hexBox;
	}

	private void syncHex() {
		if (hexBox == null || picker == null) return;
		hexBox.setText(String.format("%06X", picker.argb() & 0xFFFFFF));
		hexBefore = hexBox.getText();
	}

	/** Six chiffres hexadécimaux tapés : la couleur s'applique aussitôt */
	private void hexChanged() {
		if (hexBox == null || picker == null) return;
		String v = hexBox.getText();
		String clean = v.replaceAll("[^0-9a-fA-F]", "");
		if (!clean.equals(v)) hexBox.setText(clean);
		hexBefore = hexBox.getText();
		if (clean.length() != 6) return;
		picker.load((picker.a << 24) | Integer.parseInt(clean, 16));
		picker.apply();
	}

	private void closePicker() {
		if (picker != null && picker.argb() != (picker.alpha ? picker.initial : picker.initial | 0xFF000000)) {
			AloriaHud.config().global().addRecentColor(picker.argb());
		}
		picker = null;
		hexBox = null;
	}

	// ---------------------------------------------------------------- souris et clavier

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		if (hexBox != null) hexBox.mouseClicked(mouseX, mouseY, button);
		if (search != null && searchVisible) search.mouseClicked(mouseX, mouseY, button);
		super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	protected void typed(char id, int code) {
		if (hexBox != null && hexBox.isFocused()) {
			hexBox.keyPressed(id, code);
			if (!hexBox.getText().equals(hexBefore)) hexChanged();
		} else if (search != null && search.isFocused()) {
			search.keyPressed(id, code);
			if (!search.getText().equals(query)) {
				query = search.getText();
				scroll = 0;
			}
		}
	}

	@Override
	public void tick() {
		if (hexBox != null) hexBox.tick();
		if (search != null) search.tick();
	}

	@Override
	protected void scrolled(int mouseX, int mouseY, int amount) {
		if (picker != null) return;
		if (editing != null) optionsScroll = Math.max(0, optionsScroll - amount * 16);
		else scroll = Draw.clamp(scroll - amount * 20, 0, Math.max(0, gridContent - gridView));
	}

	/** Pour l'auto-test : défilement comme à la molette */
	public void scrollForTest(int amount) {
		scrolled(0, 0, amount);
	}

	@Override
	public void onClose() {
		// Échap ferme d'abord le sélecteur, puis les réglages, puis le menu
		if (picker != null) closePicker();
		else if (editing != null) editing = null;
		else super.onClose();
	}

	@Override
	public void removed() {
		// Quitter le menu applique les packs cochés (une seule fois)
		applyPacks();
		AloriaHud.config().save();
		if (optionsChanged) client.options.save();
	}
}
