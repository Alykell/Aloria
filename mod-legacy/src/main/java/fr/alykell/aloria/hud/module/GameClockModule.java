package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.G;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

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

	/** Heure du monde en ticks depuis sa création (midi en aperçu, sans partie) */
	private static long time(MinecraftClient mc) {
		return mc.world == null ? 6000 : mc.world.getTimeOfDay();
	}

	/** Tick 0 = 6 h du matin, 1 000 ticks par heure */
	private static String value(long time, ModuleSettings s) {
		int tick = (int) (((time % DAY) + DAY) % DAY);
		if (s.clockTicks) return Tr.tr("gameclock.ticks", tick);
		int hours = (tick / 1000 + 6) % 24;
		int minutes = tick % 1000 * 60 / 1000;
		return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
	}

	private static String day(long time) {
		return Tr.tr("gameclock.day", Math.floorDiv(time, (long) DAY) + 1);
	}

	private static int textLeft(MinecraftClient mc) {
		return PAD + (mc.world != null ? ICON + 4 : 1);
	}

	@Override
	public int width(MinecraftClient mc, G g, ModuleSettings s, boolean preview) {
		long time = time(mc);
		return textLeft(mc) + g.textWidth(value(time, s) + "  ") + g.textWidth(day(time)) + PAD + 1;
	}

	@Override
	public int height(MinecraftClient mc, G g, ModuleSettings s, boolean preview) {
		return (mc.world != null ? ICON : 9) + PAD * 2;
	}

	@Override
	public void draw(G g, MinecraftClient mc, ModuleSettings s, boolean preview) {
		int h = height(mc, g, s, preview);
		Draw.panel(g, 0, 0, width(mc, g, s, preview), h, s);
		if (mc.world != null) g.item(new ItemStack(Items.CLOCK), PAD, PAD);
		long time = time(mc);
		String value = value(time, s) + "  ";
		int x = textLeft(mc);
		int y = (h - 8) / 2;
		g.text(value, x, y, Theme.WHITE, s.shadow);
		g.text(day(time), x + g.textWidth(value), y, Draw.textColor(s), s.shadow);
	}
}
