package fr.alykell.aloria.hud.screen;

import com.mojang.blaze3d.platform.InputConstants;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.Fonts;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.Gfx;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.UiAtlas.Icon;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;

/**
 * Base des écrans Aloria : dessin maison (cadres arrondis, boutons) et zones cliquables
 * enregistrées pendant le rendu, puis testées au clic. Gère aussi les zones « glissables »
 * (curseurs, sélecteur de couleur) qui suivent la souris tant que le bouton est enfoncé.
 */
public abstract class AloriaScreen extends Screen {
	protected final @Nullable Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private final List<Hit> pending = new ArrayList<>();
	private final Map<String, Drag> drags = new HashMap<>();
	private @Nullable String dragging;
	/** Zone visible pour les clics (contenu qui défile) : en dehors, les zones ne sont pas cliquables */
	private int clipTop = Integer.MIN_VALUE;
	private int clipBottom = Integer.MAX_VALUE;

	/** id : nom stable de la zone, utilisé par l'auto-test */
	protected record Hit(String id, int x, int y, int w, int h, Runnable action) {
		boolean contains(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	/** Zone glissable : la position de la souris y est convertie en valeurs de 0 à 1 */
	private record Drag(int x, int y, int w, int h, DragHandler handler) {
		void apply(double mx, double my) {
			float fx = (float) Mth.clamp((mx - x) / Math.max(1, w - 1), 0, 1);
			float fy = (float) Mth.clamp((my - y) / Math.max(1, h - 1), 0, 1);
			handler.update(fx, fy);
		}
	}

	@FunctionalInterface
	protected interface DragHandler {
		void update(float fx, float fy);
	}

	protected AloriaScreen(Component title, @Nullable Screen parent) {
		super(title);
		this.parent = parent;
	}

	// ---------------------------------------------------------------- zones cliquables

	protected void onClick(String id, int x, int y, int w, int h, Runnable action) {
		int y0 = Math.max(y, clipTop);
		int y1 = Math.min(y + h, clipBottom);
		if (y1 > y0) pending.add(new Hit(id, x, y0, w, y1 - y0, action));
	}

	/** Limite les zones cliquables suivantes à une bande verticale (contenu qui défile) */
	protected void clip(int top, int bottom) {
		clipTop = top;
		clipBottom = bottom;
	}

	protected void unclip() {
		clipTop = Integer.MIN_VALUE;
		clipBottom = Integer.MAX_VALUE;
	}

	/** Zone glissable : un clic démarre le glisser et applique tout de suite la position */
	protected void onDrag(String id, int x, int y, int w, int h, DragHandler handler) {
		Drag drag = new Drag(x, y, w, h, handler);
		drags.put(id, drag);
		onClick(id, x, y, w, h, () -> {
			dragging = id;
			drag.apply(lastClickX, lastClickY);
		});
	}

	protected boolean isDragging(String id) {
		return id.equals(dragging);
	}

	/** Centre d'une zone cliquable (coordonnées de l'interface), ou null si absente de l'image courante */
	public int @Nullable [] hitCenter(String id) {
		for (Hit hit : hits) {
			if (hit.id().equals(id)) return new int[] {hit.x() + hit.w() / 2, hit.y() + hit.h() / 2};
		}
		return null;
	}

	private double lastClickX;
	private double lastClickY;
	private int frame;

	/** Nombre d'images dessinées : l'auto-test attend une image neuve après chaque clic */
	/** Fondu d'ouverture terminé (auto-test) */
	public boolean settled() {
		return opened >= 1;
	}

	public int frame() {
		return frame;
	}

	@Override
	public final void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		//#if MC < 12106
		//$$ // Avant 1.21.6, le jeu dessine le fond des écrans trop tard (par-dessus le menu), ou pas du tout (avant 1.20.2)
		//$$ background(g, mouseX, mouseY);
		//#endif
		pending.clear();
		drags.clear();
		unclip();
		long now = System.nanoTime();
		step = lastDraw == 0 ? 0 : Math.min(1, (now - lastDraw) / 1e6f / ANIMATION_MS);
		lastDraw = now;
		opened = Math.min(1, opened + step);
		Gfx.opacity = opened;
		try {
			draw(g, mouseX, mouseY);
		} finally {
			Gfx.opacity = 1;
		}
		animations.values().removeIf(animation -> animation.frame != frame);
		unclip();
		// Les zones de l'image précédente restent valides jusqu'à ce que celle-ci soit complète
		hits.clear();
		hits.addAll(pending);
		frame++;
		// Champs de texte : devant tout le reste, sélecteur de couleur compris
		Gfx.above(g, 500, () -> super.extractRenderState(g, mouseX, mouseY, a));
	}

	protected abstract void draw(GuiGraphicsExtractor g, int mouseX, int mouseY);

	// ---------------------------------------------------------------- animations

	/** Durée des survols, des interrupteurs et du fondu d'ouverture */
	private static final float ANIMATION_MS = 150;

	private static final class Animation {
		float value;
		int frame;
	}

	private final Map<String, Animation> animations = new HashMap<>();
	private long lastDraw;
	private float step;
	private float opened;

	/** Va de 0 à 1 en 150 ms quand « on » passe à vrai, et inversement ; part directement de son état la première fois */
	protected float animate(String id, boolean on) {
		Animation a = animations.get(id);
		if (a == null) {
			a = new Animation();
			a.value = on ? 1 : 0;
			animations.put(id, a);
		} else if (a.frame != frame) a.value = Mth.clamp(a.value + (on ? step : -step), 0, 1);
		a.frame = frame;
		return a.value * a.value * (3 - 2 * a.value);
	}

	//#if MC < 12109
	//$$ /** Avant 1.21.9, les clics arrivent en trois nombres : on les regroupe comme dans les versions récentes */
	//$$ public record Click(double x, double y, int button) {
	//$$ }
	//$$
	//#endif
	/** Clic gauche sur une zone enregistrée ; sinon laisse l'écran gérer */
	@Override
	//#if MC >= 12109
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (var child : children()) {
			if (child.isMouseOver(event.x(), event.y())) return super.mouseClicked(event, doubleClick);
		}
	//#else
	//$$ public boolean mouseClicked(double mouseX, double mouseY, int button) {
	//$$ 	Click event = new Click(mouseX, mouseY, button);
	//$$ 	for (var child : children()) {
	//$$ 		if (child.isMouseOver(event.x(), event.y())) return super.mouseClicked(mouseX, mouseY, button);
	//$$ 	}
	//#endif
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit hit = hits.get(i);
				if (hit.contains(event.x(), event.y())) {
					lastClickX = event.x();
					lastClickY = event.y();
					hit.action().run();
					return true;
				}
			}
		}
		return clicked(event);
	}

	protected boolean clicked(MouseButtonEvent event) {
		return false;
	}

	@Override
	//#if MC >= 12109
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
	//#else
	//$$ public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
	//$$ 	Click event = new Click(mouseX, mouseY, button);
	//#endif
		Drag drag = dragging == null ? null : drags.get(dragging);
		if (drag == null) return false;
		drag.apply(event.x(), event.y());
		return true;
	}

	@Override
	//#if MC >= 12109
	public boolean mouseReleased(MouseButtonEvent event) {
	//#else
	//$$ public boolean mouseReleased(double mouseX, double mouseY, int button) {
	//#endif
		dragging = null;
		return true;
	}

	/** Fond derrière l'écran (par défaut : voile sombre) ; redéfini par les écrans qui veulent voir le jeu */
	protected void background(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(0, 0, width, height, Theme.withAlpha(0, Math.round(0x66 * opened)));
	}

	//#if MC >= 12002
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		//#if MC >= 12106
		background(g, mouseX, mouseY);
		//#endif
	}
	//#endif

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	// ---------------------------------------------------------------- dessin

	protected static boolean hovered(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	/** Rayons de l'interface : bouton 5, carte 7, fenêtre 12 ; les petites pièces suivent leur taille */
	protected static final float BUTTON_RADIUS = 5;
	protected static final float CARD_RADIUS = 7;

	private static float radius(int w, int h) {
		int side = Math.min(w, h);
		return side <= 6 ? side / 2f : side < 16 ? 3 : BUTTON_RADIUS;
	}

	protected static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		Draw.smooth(g, x, y, w, h, radius(w, h), color);
	}

	protected static void roundOutline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		Draw.smoothOutline(g, x, y, w, h, radius(w, h), true, color);
	}

	protected static Component bold(String text) {
		return Fonts.bold(Fonts.menu(), text);
	}

	/** Texte dans la police des menus */
	protected void text(GuiGraphicsExtractor g, String text, int x, int y, int color, boolean shadow) {
		text(g, Fonts.menuText(text), x, y, color, shadow);
	}

	protected void text(GuiGraphicsExtractor g, Component text, int x, int y, int color, boolean shadow) {
		// Presque transparent : les anciennes versions du jeu dessineraient le texte opaque
		if (Gfx.opacity > 0.05f) g.text(font, text, x, y, Gfx.fade(color), shadow);
	}

	/** Petit texte (états, nombres, explications) */
	protected void small(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		text(g, Fonts.menuSmall(text), x, y, color, false);
	}

	protected int smallW(String text) {
		return font.width(Fonts.menuSmall(text));
	}

	/** Texte centré, sans ombre (l'ombre dédoublait le texte foncé posé sur les couleurs d'accent) */
	protected void centered(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		text(g, text, x - w(text) / 2, y, color, false);
	}

	protected int w(String text) {
		return font.width(Fonts.menuText(text));
	}

	/** Bleu d'Aloria : boutons principaux, interrupteurs, curseurs et cases cochées */
	protected int accent = Theme.UI_ACCENT;

	/** Texte lisible posé sur la couleur d'accent */
	protected static final int ON_ACCENT = Theme.WHITE;

	/** Bouton plat ; « primary » = action principale, en pilule et en dégradé */
	protected void button(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int w, int h, String label, boolean primary, Runnable action) {
		buttonWithId("btn:" + label, g, mouseX, mouseY, x, y, w, h, label, primary, action);
	}

	protected void buttonWithId(String id, GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int w, int h, String label, boolean primary, Runnable action) {
		iconButton(id, g, mouseX, mouseY, x, y, w, h, null, label, primary, action);
	}

	/** « ‹ Retour » : renvoie sa largeur */
	protected int backButton(GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, Runnable action) {
		String label = Tr.tr("menu.back");
		int w = w(label) + 25;
		iconButton("btn:" + label, g, mouseX, mouseY, x, y, w, 16, Icon.PREVIOUS, label, false, action);
		return w;
	}

	/** Titre d'une page ou d'un panneau (police des titres, bleu clair) */
	protected void title(GuiGraphicsExtractor g, String title, int x, int y) {
		text(g, Fonts.title(title), x, y, Theme.UI_TITLE, false);
	}

	/** Bouton, avec une icône devant le texte si icon n'est pas null */
	protected void iconButton(String id, GuiGraphicsExtractor g, int mouseX, int mouseY, int x, int y, int w, int h, @Nullable Icon leading,
		String label, boolean primary, Runnable action) {
		float hover = animate(id, hovered(mouseX, mouseY, x, y, w, h));
		int color;
		if (primary) {
			if (hover > 0) Draw.glow(g, x, y, w, h, Theme.withAlpha(Theme.LAGOON, Math.round(0x55 * hover)));
			int from = Theme.mix(Theme.SEA, Theme.WHITE, 0.15f * hover);
			int to = Theme.mix(Theme.LAGOON, Theme.WHITE, 0.15f * hover);
			Draw.smooth(g, x, y, w, h, h / 2f, from, Theme.mix(from, to, 0.3f), to, Theme.mix(from, to, 0.7f));
			color = ON_ACCENT;
		} else {
			Draw.smooth(g, x, y, w, h, BUTTON_RADIUS, Theme.mix(Theme.UI_CARD, Theme.UI_CARD_HOVER, hover));
			Draw.smoothOutline(g, x, y, w, h, BUTTON_RADIUS, true, Theme.mix(Theme.UI_LINE, Theme.UI_LINE_HOVER, hover));
			color = Theme.mix(Theme.UI_TEXT, Theme.WHITE, hover);
		}
		Icon icon = symbol(label);
		if (leading != null) {
			Draw.icon(g, leading, x + 10, y + h / 2f, color);
			text(g, label, x + 17, y + (h - 8) / 2, color, false);
		} else if (icon != null) Draw.icon(g, icon, x + w / 2f, y + h / 2f, color);
		else if (w(label) > w - 8 && smallW(label) <= w - 8) small(g, label, x + (w - smallW(label)) / 2, y + (h - 7) / 2, color);
		else {
			// Trop long même en petit (police du jeu) : coupé avec « … »
			String shown = label;
			while (w(shown) > w - 8 && shown.length() > 1) shown = shown.substring(0, shown.length() - 2) + "…";
			text(g, shown, x + (w - w(shown)) / 2, y + (h - 8) / 2, color, false);
		}
		onClick(id, x, y, w, h, action);
	}

	/** Boutons d'un seul signe : dessinés en icône lisse */
	private static @Nullable Icon symbol(String label) {
		return switch (label) {
			case "✕" -> Icon.CLOSE;
			case "‹" -> Icon.PREVIOUS;
			case "›" -> Icon.NEXT;
			case "-", "−" -> Icon.MINUS;
			case "+" -> Icon.PLUS;
			default -> null;
		};
	}

	/** Interrupteur on/off : 22 × 12, calé à droite d'une place de 24 */
	protected void toggle(String id, GuiGraphicsExtractor g, int x, int y, boolean on, Runnable action) {
		float t = animate(id, on);
		Draw.smooth(g, x + 2, y, 22, 12, 6, Theme.mix(Theme.UI_TRACK, accent, t));
		Draw.smooth(g, x + 4 + 10 * t, y + 2, 8, 8, 4, Theme.mix(Theme.UI_MUTED, Theme.WHITE, t));
		onClick(id, x - 2, y - 2, 28, 16, action);
	}

	/** Curseur horizontal ; t est la valeur entre 0 et 1 */
	protected void slider(GuiGraphicsExtractor g, int mouseX, int mouseY, String id, int x, int y, int w, float t, DoubleConsumer set) {
		float knob = x + Mth.clamp(t, 0, 1) * (w - 8);
		Draw.smooth(g, x, y + 4, w, 4, 2, Theme.UI_TRACK);
		Draw.smooth(g, x, y + 4, knob - x + 4, 4, 2, accent);
		float hover = animate(id, isDragging(id) || hovered(mouseX, mouseY, Math.round(knob), y, 8, 12));
		if (hover > 0) Draw.smooth(g, knob - 2, y, 12, 12, 6, Theme.withAlpha(Theme.LAGOON, Math.round(0x80 * hover)));
		Draw.smooth(g, knob - 0.5f, y + 1.5f, 9, 9, 4.5f, Theme.mix(Theme.UI_TEXT, Theme.WHITE, hover));
		// La valeur suit le centre du bouton : on retire sa demi-largeur aux deux bouts
		onDrag(id, x, y - 2, w, 16, (fx, fy) -> set.accept(Mth.clamp((fx * (w - 1) - 4) / (w - 8), 0, 1)));
	}

	/** Barre de défilement de 3 px */
	protected void scrollbar(GuiGraphicsExtractor g, int x, int top, int view, int content, int offset) {
		if (content <= view) return;
		Draw.smooth(g, x, top, 3, view, 1.5f, 0x1F93B6C6);
		int thumb = Math.max(12, view * view / content);
		Draw.smooth(g, x, top + (view - thumb) * offset / (float) (content - view), 3, thumb, 1.5f, Theme.LAGOON);
	}
}
