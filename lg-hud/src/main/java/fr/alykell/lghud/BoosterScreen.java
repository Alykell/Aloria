package fr.alykell.lghud;

import com.mojang.blaze3d.platform.InputConstants;
import fr.alykell.lghud.Boosters.Active;
import fr.alykell.lghud.BoosterHud.Bounds;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/** Place et style des boosters : glisser à la souris, molette pour la taille, boutons en bas. Ouvert par /lghud ou /options → LG-HUD. */
public final class BoosterScreen extends Screen {
	private static final int SNAP = 6;
	private static final int BUTTON_W = 96;
	private static final int BUTTON_GAP = 4;
	private static final int LINE = 0xFF5CC8E0;

	private final Screen parent;
	private boolean dragging;
	private double grabX;
	private double grabY;
	/** Repères affichés quand l'affichage s'aligne sur le centre, -1 = aucun */
	private int guideX = -1;
	private int guideY = -1;

	public BoosterScreen(Screen parent) {
		super(Component.literal("Boosters LG-HUD"));
		this.parent = parent;
	}

	private static List<Active> rows() {
		List<Active> rows = Boosters.active();
		return rows.isEmpty() ? BoosterHud.example() : rows;
	}

	private Bounds bounds() {
		return BoosterHud.bounds(rows(), width, height);
	}

	@Override
	protected void init() {
		Options o = Options.get();
		button(0, o.boosterBackground ? "Fond : oui" : "Fond : non", () -> o.boosterBackground = !o.boosterBackground);
		button(1, o.boosterNunito ? "Police : Aloria" : "Police : jeu", () -> o.boosterNunito = !o.boosterNunito);
		button(2, "Couleur", () -> o.boosterColor = Math.floorMod(o.boosterColor + 1, BoosterHud.COLORS.length));
		button(3, "Réinitialiser", o::resetBoosters);
		button(4, "Terminé", this::onClose);
	}

	private void button(int index, String label, Runnable action) {
		int x = (width - 5 * BUTTON_W - 4 * BUTTON_GAP) / 2 + index * (BUTTON_W + BUTTON_GAP);
		int y = height - 70;
		int w = BUTTON_W;
		// Fenêtre étroite : les boutons rétrécissent au lieu de sortir de l'écran
		if (x < BUTTON_GAP || width < 5 * (BUTTON_W + BUTTON_GAP)) {
			w = (width - 6 * BUTTON_GAP) / 5;
			x = BUTTON_GAP + index * (w + BUTTON_GAP);
		}
		addRenderableWidget(Button.builder(Component.literal(label), b -> {
			action.run();
			if (minecraft.gui.screen() == this) rebuildWidgets();
		}).bounds(x, y, w, 20).build());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		g.fill(0, 0, width, height, 0x30000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
		Bounds b = bounds();
		BoosterHud.draw(g, rows(), b);
		int outline = dragging || b.contains(mouseX, mouseY) ? LINE : 0x60FFFFFF;
		g.horizontalLine(b.x() - 2, b.x() + b.width() + 1, b.y() - 2, outline);
		g.horizontalLine(b.x() - 2, b.x() + b.width() + 1, b.y() + b.height() + 1, outline);
		g.verticalLine(b.x() - 2, b.y() - 2, b.y() + b.height() + 1, outline);
		g.verticalLine(b.x() + b.width() + 1, b.y() - 2, b.y() + b.height() + 1, outline);
		if (guideX >= 0) g.verticalLine(guideX, 0, height, LINE);
		if (guideY >= 0) g.horizontalLine(0, width, guideY, LINE);
		String help = "Glisse les boosters pour les déplacer · molette : taille (" + Math.round(Options.get().boosterScale * 100) + " %)";
		int half = font.width(help) / 2 + 6;
		g.fill(width / 2 - half, height - 88, width / 2 + half, height - 73, 0xD00A1C2C);
		g.centeredText(font, help, width / 2, height - 84, 0xFFFFFFFF);
		super.extractRenderState(g, mouseX, mouseY, a);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		Bounds b = bounds();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !b.contains(event.x(), event.y())) return false;
		dragging = true;
		grabX = event.x() - b.x();
		grabY = event.y() - b.y();
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (!dragging) return super.mouseDragged(event, dx, dy);
		Bounds b = bounds();
		int x = (int) Math.round(event.x() - grabX);
		int y = (int) Math.round(event.y() - grabY);
		int middleX = (width - b.width()) / 2;
		int middleY = (height - b.height()) / 2;
		guideX = Math.abs(x - middleX) <= SNAP ? width / 2 : -1;
		guideY = Math.abs(y - middleY) <= SNAP ? height / 2 : -1;
		BoosterHud.place(guideX >= 0 ? middleX : x, guideY >= 0 ? middleY : y, b, width, height);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = false;
		guideX = -1;
		guideY = -1;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (!bounds().contains(x, y)) return super.mouseScrolled(x, y, scrollX, scrollY);
		Options o = Options.get();
		o.boosterScale = Mth.clamp(Math.round((o.boosterScale + (float) Math.signum(scrollY) * 0.1f) * 10) / 10f, 0.5f, 3f);
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	/** Aussi quand le serveur ferme l'écran */
	@Override
	public void removed() {
		Options.get().save();
	}
}
