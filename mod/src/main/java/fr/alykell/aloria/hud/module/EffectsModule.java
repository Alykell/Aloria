package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.Fonts;
import fr.alykell.aloria.hud.Gfx;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Effets actifs façon inventaire : icône de l'effet, nom avec niveau, temps restant. */
public final class EffectsModule extends HudModule {
	/** Ligne : icône d'un effet du jeu, ou objet (effet ajouté par un autre mod) quand `effect` est null */
	private record Row(@org.jspecify.annotations.Nullable Holder<MobEffect> effect, ItemStack icon, String name, String detail, String duration) {
		int nameWidth(Minecraft mc, ModuleSettings s) {
			int width = Fonts.width(mc, s.font, name);
			return detail.isEmpty() ? width : width + GAP + Fonts.width(mc, s.font, detail);
		}
	}

	/** Effet propre à un serveur, que le jeu ne connaît pas : texture d'un objet, nom, précision en blanc (« +33% », ou vide) */
	public record ExtraEffect(ItemStack icon, String name, String detail, int seconds) {
	}

	private static final List<Supplier<List<ExtraEffect>>> EXTRAS = new ArrayList<>();

	/** Pour les mods qui dépendent d'Aloria HUD (LG-HUD) : effets affichés à la suite de ceux du jeu, relus à chaque image */
	public static void addSource(Supplier<List<ExtraEffect>> source) {
		EXTRAS.add(source);
	}

	private static final String[] ROMAN = {"", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};
	/** Au-delà d'un jour : effet sans fin posé par un serveur (vision nocturne permanente…), affiché ∞ */
	private static final int ENDLESS = 24 * 3600 * 20;
	private static final int PAD = 4;
	/** Entre le nom et sa précision */
	private static final int GAP = 4;
	private static final int ICON = 18;
	private static final int ROW = 22;

	public EffectsModule() {
		super("effects");
	}

	@Override
	public ModuleSettings defaults() {
		return new ModuleSettings(false, 0f, 0.3f);
	}

	@Override
	public String hint() {
		return Tr.tr("hint.effects");
	}

	@Override
	public String category() {
		return "pvp";
	}

	@Override
	public boolean hasContent(Minecraft mc) {
		if (mc.player == null) return false;
		return !mc.player.getActiveEffects().isEmpty() || EXTRAS.stream().anyMatch(source -> !source.get().isEmpty());
	}

	private static String duration(MobEffectInstance effect) {
		if (effect.isInfiniteDuration() || effect.getDuration() > ENDLESS) return "∞";
		return duration(effect.getDuration() / 20);
	}

	private static String duration(int seconds) {
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	private static String name(Holder<MobEffect> effect, int amplifier) {
		return effect.value().getDisplayName().getString() + (amplifier >= 0 && amplifier < ROMAN.length ? ROMAN[amplifier] : " " + (amplifier + 1));
	}

	private static List<Row> rows(Minecraft mc, boolean preview) {
		List<Row> rows = new ArrayList<>();
		if (mc.player != null) {
			for (MobEffectInstance effect : mc.player.getActiveEffects()) {
				rows.add(new Row(effect.getEffect(), ItemStack.EMPTY, name(effect.getEffect(), effect.getAmplifier()), "", duration(effect)));
			}
			for (Supplier<List<ExtraEffect>> source : EXTRAS) {
				for (ExtraEffect extra : source.get()) rows.add(new Row(null, extra.icon(), extra.name(), extra.detail(), duration(extra.seconds())));
			}
		}
		if (rows.isEmpty() && preview) {
			rows.add(new Row(MobEffects.SPEED, ItemStack.EMPTY, name(MobEffects.SPEED, 1), "", "1:30"));
			rows.add(new Row(MobEffects.STRENGTH, ItemStack.EMPTY, name(MobEffects.STRENGTH, 0), "", "0:45"));
		}
		return rows;
	}

	@Override
	public int width(Minecraft mc, ModuleSettings s, boolean preview) {
		int text = 0;
		for (Row row : rows(mc, preview)) text = Math.max(text, Math.max(row.nameWidth(mc, s), Fonts.width(mc, s.font, row.duration())));
		return PAD * 2 + ICON + 5 + text;
	}

	@Override
	public int height(Minecraft mc, ModuleSettings s, boolean preview) {
		return Math.max(1, rows(mc, preview).size()) * ROW - 4 + PAD * 2;
	}

	@Override
	public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
		Draw.panel(g, 0, 0, width(mc, s, preview), height(mc, s, preview), s);
		int y = PAD;
		for (Row row : rows(mc, preview)) {
			if (row.effect() == null) {
				g.item(row.icon(), PAD + 1, y + 1);
			} else {
			//#if MC >= 12106
			Gfx.sprite(g, Hud.getMobEffectSprite(row.effect()), PAD, y, ICON, ICON, 1f);
			//#else
			//$$ Gfx.atlasSprite(g, mc.getMobEffectTextures().get(row.effect()), PAD, y, ICON, ICON);
			//#endif
			}
			Fonts.draw(g, mc, s.font, row.name(), PAD + ICON + 5, y, Draw.textColor(s), s.shadow);
			if (!row.detail().isEmpty()) {
				Fonts.draw(g, mc, s.font, row.detail(), PAD + ICON + 5 + Fonts.width(mc, s.font, row.name()) + GAP, y, Theme.WHITE, s.shadow);
			}
			Fonts.draw(g, mc, s.font, row.duration(), PAD + ICON + 5, y + 9, Theme.WHITE, s.shadow);
			y += ROW;
		}
	}
}
