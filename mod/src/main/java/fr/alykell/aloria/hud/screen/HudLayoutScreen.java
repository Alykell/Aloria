package fr.alykell.aloria.hud.screen;

import com.mojang.blaze3d.platform.InputConstants;
import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.HudRenderer;
import fr.alykell.aloria.hud.HudRenderer.Bounds;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import fr.alykell.aloria.hud.module.HudModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#if MC >= 12109
import net.minecraft.client.input.KeyEvent;
//#endif
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Disposition du HUD : on glisse les modules à la souris (aimantés aux bords, au centre et
 * aux autres modules), la molette change leur taille, clic droit ouvre leurs réglages.
 */
public class HudLayoutScreen extends AloriaScreen {
	private static final int SNAP = 6;

	private final List<int[]> guides = new ArrayList<>();
	private @Nullable HudModule selected;
	private @Nullable HudModule dragging;
	private double dragOffsetX;
	private double dragOffsetY;

	public HudLayoutScreen(HudMenuScreen menu) {
		super(Component.literal(Tr.tr("layout.title")), menu);
	}

	private ModuleSettings settings(HudModule m) {
		return AloriaHud.config().get(m);
	}

	/** Modules visibles dans la disposition : actifs et ayant une place à l'écran */
	private boolean placed(HudModule m) {
		return m.placeable() && settings(m).enabled;
	}

	private Bounds bounds(HudModule m) {
		return HudRenderer.bounds(minecraft, m, settings(m), width, height, true);
	}

	private @Nullable HudModule moduleAt(double x, double y) {
		List<HudModule> modules = AloriaHud.modules();
		for (int i = modules.size() - 1; i >= 0; i--) {
			HudModule m = modules.get(i);
			if (placed(m) && bounds(m).contains(x, y)) return m;
		}
		return null;
	}

	@Override
	protected void background(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		g.fill(0, 0, width, height, 0x30000000);
		// Repères discrets : centre de l'écran
		g.verticalLine(width / 2, 0, height, 0x14FFFFFF);
		g.horizontalLine(0, width, height / 2, 0x14FFFFFF);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		HudModule hovered = dragging != null ? dragging : moduleAt(mouseX, mouseY);

		for (HudModule module : AloriaHud.modules()) {
			ModuleSettings s = settings(module);
			if (!placed(module)) continue;
			Bounds b = bounds(module);
			float light = animate("module:" + module.id(), module == hovered || module == selected);
			if (light > 0) Draw.smooth(g, b.x() - 2, b.y() - 2, b.width() + 4, b.height() + 4, 4, Theme.withAlpha(Theme.LAGOON, Math.round(0x22 * light)));
			HudRenderer.drawModule(g, minecraft, module, s, b, true);
			int outline = module == selected ? Theme.LAGOON : Theme.mix(0x40FFFFFF, 0xB0FFFFFF, light);
			Draw.smoothOutline(g, b.x() - 2, b.y() - 2, b.width() + 4, b.height() + 4, 4, module != selected, outline);
		}

		for (int[] guide : guides) {
			if (guide[0] == 0) g.verticalLine(guide[1], 0, height, Theme.LAGOON);
			else g.horizontalLine(0, width, guide[1], Theme.LAGOON);
		}

		if (hovered != null && dragging == null) {
			Bounds b = bounds(hovered);
			String name = hovered.name();
			int tw = smallW(name) + 12;
			int ty = b.y() > 16 ? b.y() - 15 : b.y() + b.height() + 4;
			Draw.smooth(g, b.x() - 2, ty, tw, 12, 6, Theme.UI_PANEL);
			small(g, name, b.x() + 4, ty + 2, Theme.LAGOON);
		}

		if (selected != null && placed(selected) && dragging == null && selected.fixedAnchor() == null) drawAnchor(g, mouseX, mouseY, selected);

		// Barre d'outils en bas au centre, au-dessus de la barre d'objets (les modules sont rarement là)
		String hint = Tr.tr("layout.hint");
		String done = Tr.tr("layout.done");
		int doneW = w(done) + 24;
		int barW = 12 + w(hint) + 12 + doneW + 3;
		int bx = (width - barW) / 2;
		int by = height - 70;
		bar(g, bx, by, barW, 24);
		text(g, hint, bx + 12, by + 8, Theme.UI_TEXT, false);
		button(g, mouseX, mouseY, bx + barW - doneW - 3, by + 3, doneW, 18, done, true, this::onClose);
	}

	/** Barre en pilule (aide, réglage de l'ancrage) */
	private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Draw.smooth(g, x, y, w, h, h / 2f, Theme.UI_PANEL);
		Draw.smoothOutline(g, x, y, w, h, h / 2f, true, Theme.UI_LINE);
	}

	/** Les neuf points autour du module choisi : le gros point bleu est le côté d'où il s'agrandit */
	private void drawAnchor(GuiGraphicsExtractor g, int mouseX, int mouseY, HudModule module) {
		ModuleSettings s = settings(module);
		Bounds b = bounds(module);
		String active = s.effectiveAnchor();
		boolean auto = ModuleSettings.AUTO.equals(s.anchor);
		int bx = b.x() - 2;
		int by = b.y() - 2;
		int bw = b.width() + 4;
		int bh = b.height() + 4;
		for (String a : ModuleSettings.ANCHORS) {
			float fx = bx + ModuleSettings.fx(a) * bw;
			float fy = by + ModuleSettings.fy(a) * bh;
			int px = Math.round(fx);
			int py = Math.round(fy);
			boolean hover = hovered(mouseX, mouseY, px - 4, py - 4, 9, 9);
			if (a.equals(active)) {
				Draw.dot(g, fx, fy, 9, 0x99000000);
				Draw.dot(g, fx, fy, 7, Theme.LAGOON);
			} else {
				Draw.dot(g, fx, fy, 6, 0x80000000);
				Draw.dot(g, fx, fy, hover ? 5 : 4, hover ? Theme.LAGOON : Theme.WHITE);
			}
			onClick("anchor:" + a, px - 4, py - 4, 9, 9, () -> {
				Bounds now = bounds(module);
				s.setAnchor(a, now.x(), now.y(), now.width(), now.height(), width, height);
			});
		}

		// Bandeau : de quel côté il grandit, et retour à l'automatique
		String h = Tr.tr(active.charAt(1) == 'l' ? "layout.grow.right" : active.charAt(1) == 'r' ? "layout.grow.left" : "layout.grow.sides");
		String v = Tr.tr(active.charAt(0) == 't' ? "layout.grow.down" : active.charAt(0) == 'b' ? "layout.grow.up" : "layout.grow.both");
		String info = module.name() + " · " + Tr.tr("layout.grows", h, v) + (auto ? " " + Tr.tr("layout.autoTag") : "");
		String autoLabel = Tr.tr("layout.auto");
		int aw = w(autoLabel) + 20;
		int barW = 12 + w(info) + 10 + aw + 3;
		int x0 = (width - barW) / 2;
		int y0 = height - 98;
		bar(g, x0, y0, barW, 22);
		text(g, info, x0 + 12, y0 + 7, Theme.UI_TEXT, false);
		buttonWithId("anchor:auto", g, mouseX, mouseY, x0 + barW - aw - 3, y0 + 3, aw, 16, autoLabel, false, () -> {
			Bounds now = bounds(module);
			s.setAnchor(ModuleSettings.AUTO, now.x(), now.y(), now.width(), now.height(), width, height);
		});
	}

	@Override
	protected boolean clicked(MouseButtonEvent event) {
		HudModule module = moduleAt(event.x(), event.y());
		selected = module;
		if (module == null) return true;
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			minecraft.gui.setScreen(new HudMenuScreen(((HudMenuScreen) parent).parentScreen(), module));
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			Bounds b = bounds(module);
			dragging = module;
			dragOffsetX = event.x() - b.x();
			dragOffsetY = event.y() - b.y();
		}
		return true;
	}

	@Override
	//#if MC >= 12109
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
	//#else
	//$$ public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
	//$$ 	Click event = new Click(mouseX, mouseY, button);
	//#endif
		if (dragging == null) return false;
		Bounds b = bounds(dragging);
		guides.clear();
		int nx = snapX((int) Math.round(event.x() - dragOffsetX), b.width());
		int ny = snapY((int) Math.round(event.y() - dragOffsetY), b.height());
		move(dragging, nx, ny, b);
		return true;
	}

	private void move(HudModule module, int x, int y, Bounds b) {
		ModuleSettings s = settings(module);
		int left = Mth.clamp(x, 0, Math.max(0, width - b.width()));
		int top = Mth.clamp(y, 0, Math.max(0, height - b.height()));
		s.place(left, top, b.width(), b.height(), width, height);
	}

	private int snapX(int x, int w) {
		List<int[]> targets = new ArrayList<>();
		targets.add(new int[] {HudRenderer.MARGIN, HudRenderer.MARGIN});
		targets.add(new int[] {width - w - HudRenderer.MARGIN, width - HudRenderer.MARGIN});
		targets.add(new int[] {(width - w) / 2, width / 2});
		for (HudModule other : AloriaHud.modules()) {
			if (other == dragging || !placed(other)) continue;
			Bounds o = bounds(other);
			targets.add(new int[] {o.x(), o.x()});
			targets.add(new int[] {o.x() + o.width() - w, o.x() + o.width()});
		}
		for (int[] t : targets) {
			if (Math.abs(x - t[0]) <= SNAP) {
				guides.add(new int[] {0, t[1]});
				return t[0];
			}
		}
		return x;
	}

	private int snapY(int y, int h) {
		List<int[]> targets = new ArrayList<>();
		targets.add(new int[] {HudRenderer.MARGIN, HudRenderer.MARGIN});
		targets.add(new int[] {height - h - HudRenderer.MARGIN, height - HudRenderer.MARGIN});
		targets.add(new int[] {(height - h) / 2, height / 2});
		for (HudModule other : AloriaHud.modules()) {
			if (other == dragging || !placed(other)) continue;
			Bounds o = bounds(other);
			targets.add(new int[] {o.y() + o.height() + 2, o.y() + o.height() + 1});
			targets.add(new int[] {o.y() - h - 2, o.y() - 1});
			targets.add(new int[] {o.y(), o.y()});
		}
		for (int[] t : targets) {
			if (Math.abs(y - t[0]) <= SNAP) {
				guides.add(new int[] {1, t[1]});
				return t[0];
			}
		}
		return y;
	}

	@Override
	//#if MC >= 12109
	public boolean mouseReleased(MouseButtonEvent event) {
	//#else
	//$$ public boolean mouseReleased(double mouseX, double mouseY, int button) {
	//#endif
		dragging = null;
		guides.clear();
		return true;
	}

	@Override
	//#if MC >= 12002
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
	//#else
	//$$ public boolean mouseScrolled(double x, double y, double scrollY) {
	//#endif
		HudModule module = moduleAt(x, y);
		if (module == null) return false;
		ModuleSettings s = settings(module);
		s.scale = Mth.clamp(Math.round((s.scale + (float) Math.signum(scrollY) * 0.1f) * 10) / 10f, 0.5f, 3f);
		selected = module;
		return true;
	}

	@Override
	//#if MC >= 12109
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		boolean shift = event.hasShiftDown();
	//#else
	//$$ public boolean keyPressed(int key, int scanCode, int modifiers) {
	//$$ 	boolean shift = hasShiftDown();
	//#endif
		// Flèches : déplacement précis du module sélectionné (Maj = 10 pixels)
		if (selected != null) {
			int step = shift ? 10 : 1;
			int dx = switch (key) {
				case InputConstants.KEY_RIGHT -> step;
				case InputConstants.KEY_LEFT -> -step;
				default -> 0;
			};
			int dy = switch (key) {
				case InputConstants.KEY_DOWN -> step;
				case InputConstants.KEY_UP -> -step;
				default -> 0;
			};
			if (dx != 0 || dy != 0) {
				Bounds b = bounds(selected);
				move(selected, b.x() + dx, b.y() + dy, b);
				return true;
			}
		}
		//#if MC >= 12109
		return super.keyPressed(event);
		//#else
		//$$ return super.keyPressed(key, scanCode, modifiers);
		//#endif
	}

	@Override
	public void removed() {
		AloriaHud.config().save();
	}
}
