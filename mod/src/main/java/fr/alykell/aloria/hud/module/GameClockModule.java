package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.Fonts;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;

/** Heure de Minecraft (HH:MM, ou en ticks) et jour en cours, avec l'horloge du jeu en icône. */
public final class GameClockModule extends HudModule {
	private static final int PAD = 3;
	private static final int ICON = 16;
	private static final int DAY = 24000;

	public GameClockModule() {
		super("gameclock");
	}

	@Override
	public ModuleSettings defaults() {
		return new ModuleSettings(false, 1f, 0.23f);
	}

	/** Heure du monde principal en ticks depuis la création (midi en aperçu, sans partie) */
	private static long time(Minecraft mc) {
		if (mc.level == null) return 6000;
		//#if MC >= 260000
		return mc.level.getOverworldClockTime();
		//#else
		//$$ return mc.level.getDayTime();
		//#endif
	}

	/** Tick 0 = 6 h du matin, 1 000 ticks par heure */
	private static String value(long time, ModuleSettings s) {
		int tick = (int) Math.floorMod(time, (long) DAY);
		if (s.clockTicks) return Tr.tr("gameclock.ticks", tick);
		int hours = (tick / 1000 + 6) % 24;
		int minutes = tick % 1000 * 60 / 1000;
		return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
	}

	private static String day(long time) {
		return Tr.tr("gameclock.day", Math.floorDiv(time, (long) DAY) + 1);
	}

	/** Pas d'objet sans partie chargée (composants non liés) : pas d'icône dans le menu principal */
	private static int textLeft(Minecraft mc) {
		return PAD + (mc.level != null ? ICON + 4 : 1);
	}

	@Override
	public int width(Minecraft mc, ModuleSettings s, boolean preview) {
		long time = time(mc);
		return textLeft(mc) + Fonts.width(mc, s.font, value(time, s) + "  ") + Fonts.width(mc, s.font, day(time)) + PAD + 1;
	}

	@Override
	public int height(Minecraft mc, ModuleSettings s, boolean preview) {
		return (mc.level != null ? ICON : 9) + PAD * 2;
	}

	@Override
	public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
		int h = height(mc, s, preview);
		Draw.panel(g, 0, 0, width(mc, s, preview), h, s);
		if (mc.level != null) g.item(new ItemStack(Items.CLOCK), PAD, PAD);
		long time = time(mc);
		String value = value(time, s) + "  ";
		int x = textLeft(mc);
		int y = (h - 8) / 2;
		Fonts.draw(g, mc, s.font, value, x, y, Theme.WHITE, s.shadow);
		Fonts.draw(g, mc, s.font, day(time), x + Fonts.width(mc, s.font, value), y, Draw.textColor(s), s.shadow);
	}
}
