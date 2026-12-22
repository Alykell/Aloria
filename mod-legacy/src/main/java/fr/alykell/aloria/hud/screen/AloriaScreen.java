package fr.alykell.aloria.hud.screen;

import com.mojang.blaze3d.platform.GlStateManager;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.G;
import fr.alykell.aloria.hud.Gfx;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.UiAtlas.Icon;
import fr.alykell.aloria.hud.Theme;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Base des écrans Aloria en 1.8.9 (même fonctionnement que le mod moderne) : dessin maison et zones cliquables
 * enregistrées pendant le rendu, puis testées au clic ; zones « glissables » (curseurs, sélecteur de couleur).
 */
public abstract class AloriaScreen extends Screen {
	protected final Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private final List<Hit> pending = new ArrayList<>();
	private final Map<String, Drag> drags = new HashMap<>();
	private String dragging;
	/** Zone visible pour les clics (contenu qui défile) : en dehors, les zones ne sont pas cliquables */
	private int clipTop = Integer.MIN_VALUE;
	private int clipBottom = Integer.MAX_VALUE;
	private double lastClickX;
	private double lastClickY;
	private int frame;

	/** id : nom stable de la zone, utilisé par l'auto-test */
	protected static final class Hit {
		final String id;
		final int x;
		final int y;
		final int w;
		final int h;
		final Runnable action;

		Hit(String id, int x, int y, int w, int h, Runnable action) {
			this.id = id;
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.action = action;
		}

		boolean contains(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + h;
		}
	}

	/** Zone glissable : la position de la souris y est convertie en valeurs de 0 à 1 */
	private static final class Drag {
		final int x;
		final int y;
		final int w;
		final int h;
		final DragHandler handler;

		Drag(int x, int y, int w, int h, DragHandler handler) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.handler = handler;
		}

		void apply(double mx, double my) {
			float fx = (float) Draw.clamp((mx - x) / Math.max(1, w - 1), 0, 1);
			float fy = (float) Draw.clamp((my - y) / Math.max(1, h - 1), 0, 1);
			handler.update(fx, fy);
		}
	}

	protected interface DragHandler {
		void update(float fx, float fy);
	}

	/** Valeur choisie avec un curseur, entre 0 et 1 */
	protected interface ValueSetter {
		void accept(float t);
	}

	protected AloriaScreen(Screen parent) {
		this.parent = parent;
	}

	// ---------------------------------------------------------------- zones cliquables

	protected void onClick(String id, int x, int y, int w, int h, Runnable action) {
		int y0 = Math.max(y, clipTop);
		int y1 = Math.min(y + h, clipBottom);
		if (y1 > y0) pending.add(new Hit(id, x, y0, w, y1 - y0, action));
	}

	protected void clip(int top, int bottom) {
		clipTop = top;
		clipBottom = bottom;
	}

	protected void unclip() {
		clipTop = Integer.MIN_VALUE;
		clipBottom = Integer.MAX_VALUE;
	}

	protected void onDrag(String id, int x, int y, int w, int h, DragHandler handler) {
		final Drag drag = new Drag(x, y, w, h, handler);
		drags.put(id, drag);
		onClick(id, x, y, w, h, () -> {
			dragging = id;
			drag.apply(lastClickX, lastClickY);
		});
	}

	protected boolean isDragging(String id) {
		return id.equals(dragging);
	}

	/** Centre d'une zone cliquable, ou null si absente de l'image courante (auto-test) */
	public int[] hitCenter(String id) {
		for (Hit hit : hits) {
			if (hit.id.equals(id)) return new int[] {hit.x + hit.w / 2, hit.y + hit.h / 2};
		}
		return null;
	}

	/** Fondu d'ouverture terminé (auto-test) */
	public boolean settled() {
		return opened >= 1;
	}

	public int frame() {
		return frame;
	}

	/** Auto-test : appui du bouton gauche à une position (début d'un glisser) */
	public void clickForTestAt(int x, int y) {
		mouseClicked(x, y, 0);
	}

	/** Auto-test : déclenche une zone cliquable par son nom, comme un clic au centre (faux si absente) */
	public boolean clickForTest(String id) {
		int[] c = hitCenter(id);
		if (c == null) return false;
		mouseClicked(c[0], c[1], 0);
		mouseReleased(c[0], c[1], 0);
		return true;
	}

	@Override
	public final void render(int mouseX, int mouseY, float delta) {
		G g = new G();
		GlStateManager.enableBlend();
		background(g, mouseX, mouseY);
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
		super.render(mouseX, mouseY, delta);
		GlStateManager.color(1, 1, 1, 1);
	}

	protected abstract void draw(G g, int mouseX, int mouseY);

	/** Fond derrière l'écran (par défaut : voile sombre) */
	protected void background(G g, int mouseX, int mouseY) {
		g.fill(0, 0, width, height, Theme.withAlpha(0, Math.round(0x66 * opened)));
	}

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
		} else if (a.frame != frame) a.value = Draw.clamp(a.value + (on ? step : -step), 0, 1);
		a.frame = frame;
		return a.value * a.value * (3 - 2 * a.value);
	}

	// ---------------------------------------------------------------- souris et clavier

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int button) {
		if (button == 0) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit hit = hits.get(i);
				if (hit.contains(mouseX, mouseY)) {
					lastClickX = mouseX;
					lastClickY = mouseY;
					hit.action.run();
					return;
				}
			}
		}
		if (!clicked(mouseX, mouseY, button)) superMouseClicked(mouseX, mouseY, button);
	}

	/** Sous Forge, les méthodes de l'écran du jeu peuvent lever IOException : on l'absorbe pour les deux versions */
	private void superMouseClicked(int mouseX, int mouseY, int button) {
		try {
			super.mouseClicked(mouseX, mouseY, button);
		} catch (Exception e) {
			throw e instanceof RuntimeException ? (RuntimeException) e : new RuntimeException(e);
		}
	}

	/** Clic hors des zones (0 = gauche, 1 = droit en 1.8.9) */
	protected boolean clicked(int mouseX, int mouseY, int button) {
		return false;
	}

	@Override
	protected void mouseDragged(int mouseX, int mouseY, int button, long time) {
		Drag drag = dragging == null ? null : drags.get(dragging);
		if (drag != null) drag.apply(mouseX, mouseY);
		else dragged(mouseX, mouseY);
	}

	/** Glisser hors des zones glissables (éditeur de disposition) */
	protected void dragged(int mouseX, int mouseY) {
	}

	@Override
	protected void mouseReleased(int mouseX, int mouseY, int button) {
		dragging = null;
		released();
	}

	protected void released() {
	}

	/** Molette : valeur positive vers le haut */
	protected void scrolled(int mouseX, int mouseY, int amount) {
	}

	@Override
	public void handleMouse() {
		try {
			super.handleMouse();
		} catch (Exception e) {
			throw e instanceof RuntimeException ? (RuntimeException) e : new RuntimeException(e);
		}
		int wheel = Mouse.getEventDWheel();
		if (wheel != 0) {
			int mx = Mouse.getEventX() * width / client.width;
			int my = height - Mouse.getEventY() * height / client.height - 1;
			scrolled(mx, my, Integer.signum(wheel));
		}
	}

	@Override
	protected void keyPressed(char id, int code) {
		if (code == 1) onClose();
		else typed(id, code);
	}

	/** Touche autre qu'Échap */
	protected void typed(char id, int code) {
	}

	/** Échap : retour à l'écran précédent */
	public void onClose() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPauseGame() {
		return false;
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

	protected static void round(G g, int x, int y, int w, int h, int color) {
		Draw.smooth(g, x, y, w, h, radius(w, h), color);
	}

	protected static void roundOutline(G g, int x, int y, int w, int h, int color) {
		Draw.smoothOutline(g, x, y, w, h, radius(w, h), true, color);
	}

	/** Texte en gras (code de formatage de la 1.8.9) */
	protected static String bold(String text) {
		return "§l" + text;
	}

	/** Texte dans la police du jeu (pas d'autre police en 1.8.9) */
	protected void text(G g, String text, int x, int y, int color, boolean shadow) {
		// Presque transparent : la 1.8.9 dessinerait le texte opaque
		if (Gfx.opacity > 0.05f) g.text(text, x, y, Gfx.fade(color), shadow);
	}

	/** Petit texte : même taille en 1.8.9 (police du jeu) */
	protected void small(G g, String text, int x, int y, int color) {
		text(g, text, x, y, color, false);
	}

	protected int smallW(String text) {
		return w(text);
	}

	/** Texte centré, sans ombre (l'ombre dédoublait le texte foncé posé sur les couleurs d'accent) */
	protected void centered(G g, String text, int x, int y, int color) {
		text(g, text, x - w(text) / 2, y, color, false);
	}

	protected int w(String text) {
		return textRenderer.getStringWidth(text);
	}

	/** Bleu d'Aloria : boutons principaux, interrupteurs, curseurs et cases cochées */
	protected int accent = Theme.UI_ACCENT;

	/** Texte lisible posé sur la couleur d'accent */
	protected static final int ON_ACCENT = Theme.WHITE;

	/** Bouton plat ; « primary » = action principale, en pilule et en dégradé */
	protected void button(G g, int mouseX, int mouseY, int x, int y, int w, int h, String label, boolean primary, Runnable action) {
		buttonWithId("btn:" + label, g, mouseX, mouseY, x, y, w, h, label, primary, action);
	}

	protected void buttonWithId(String id, G g, int mouseX, int mouseY, int x, int y, int w, int h, String label, boolean primary, Runnable action) {
		iconButton(id, g, mouseX, mouseY, x, y, w, h, null, label, primary, action);
	}

	/** « ‹ Retour » : renvoie sa largeur */
	protected int backButton(G g, int mouseX, int mouseY, int x, int y, Runnable action) {
		String label = Tr.tr("menu.back");
		int w = w(label) + 25;
		iconButton("btn:" + label, g, mouseX, mouseY, x, y, w, 16, Icon.PREVIOUS, label, false, action);
		return w;
	}

	/** Titre d'une page ou d'un panneau (police des titres, bleu clair) */
	protected void title(G g, String title, int x, int y) {
		text(g, bold(title), x, y, Theme.UI_TITLE, false);
	}

	/** Bouton, avec une icône devant le texte si icon n'est pas null */
	protected void iconButton(String id, G g, int mouseX, int mouseY, int x, int y, int w, int h, Icon leading,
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
	private static Icon symbol(String label) {
		switch (label) {
			case "✕": return Icon.CLOSE;
			case "‹": return Icon.PREVIOUS;
			case "›": return Icon.NEXT;
			case "-":
			case "−": return Icon.MINUS;
			case "+": return Icon.PLUS;
			default: return null;
		}
	}

	/** Interrupteur on/off : 22 × 12, calé à droite d'une place de 24 */
	protected void toggle(String id, G g, int x, int y, boolean on, Runnable action) {
		float t = animate(id, on);
		Draw.smooth(g, x + 2, y, 22, 12, 6, Theme.mix(Theme.UI_TRACK, accent, t));
		Draw.smooth(g, x + 4 + 10 * t, y + 2, 8, 8, 4, Theme.mix(Theme.UI_MUTED, Theme.WHITE, t));
		onClick(id, x - 2, y - 2, 28, 16, action);
	}

	/** Curseur horizontal ; t est la valeur entre 0 et 1 */
	protected void slider(G g, int mouseX, int mouseY, String id, int x, int y, int w, float t, ValueSetter set) {
		float knob = x + Draw.clamp(t, 0, 1) * (w - 8);
		Draw.smooth(g, x, y + 4, w, 4, 2, Theme.UI_TRACK);
		Draw.smooth(g, x, y + 4, knob - x + 4, 4, 2, accent);
		float hover = animate(id, isDragging(id) || hovered(mouseX, mouseY, Math.round(knob), y, 8, 12));
		if (hover > 0) Draw.smooth(g, knob - 2, y, 12, 12, 6, Theme.withAlpha(Theme.LAGOON, Math.round(0x80 * hover)));
		Draw.smooth(g, knob - 0.5f, y + 1.5f, 9, 9, 4.5f, Theme.mix(Theme.UI_TEXT, Theme.WHITE, hover));
		// La valeur suit le centre du bouton : on retire sa demi-largeur aux deux bouts
		onDrag(id, x, y - 2, w, 16, (fx, fy) -> set.accept(Draw.clamp((fx * (w - 1) - 4) / (w - 8), 0, 1)));
	}

	/** Barre de défilement de 3 px */
	protected void scrollbar(G g, int x, int top, int view, int content, int offset) {
		if (content <= view) return;
		Draw.smooth(g, x, top, 3, view, 1.5f, 0x1F93B6C6);
		int thumb = Math.max(12, view * view / content);
		Draw.smooth(g, x, top + (view - thumb) * offset / (float) (content - view), 3, thumb, 1.5f, Theme.LAGOON);
	}
}
