package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.EntityIcon;
import fr.alykell.aloria.hud.Fonts;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import fr.alykell.aloria.hud.mixin.GameModeAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bloc ou créature visé, façon Jade : icône, nom, mod d'origine et une info utile (récolte, minage, vie). */
public final class LookModule extends HudModule {
	/** bar : remplissage de 0 à 1, ou négatif s'il n'y a pas de barre */
	private record Target(@Nullable ItemStack icon, @Nullable LivingEntity model, String name, String source, List<Info> infos, float bar) {
		Target(@Nullable ItemStack icon, String name, String source, @Nullable String info, int infoColor, float bar) {
			this(icon, null, name, source, info == null ? List.of() : List.of(new Info(info, infoColor)), bar);
		}
	}

	private record Info(String text, int color) {
	}

	/** Ce que seul le serveur connaît (âge, amour), lu sur le serveur intégré en solo ou en LAN pour l'hôte */
	private record ServerInfo(int id, int age, boolean inLove, long at) {
	}

	private static volatile @Nullable ServerInfo serverInfo;
	private static volatile boolean serverPending;

	private static final int PAD = 4;
	private static final int ICON = 16;
	private static final int MODEL_W = 26;
	private static final int MODEL_H = 30;
	private static final int MIN_WIDTH = 100;
	private static final int GREEN = 0xFF7BE495;
	private static final int YELLOW = 0xFFFFD166;
	private static final int RED = 0xFFFF6B6B;
	private static final int PINK = 0xFFFF8FC7;
	private static final int GOLD = 0xFFFFC94A;

	/** Pour lire les réglages depuis les méthodes statiques */
	private static LookModule instance;

	public LookModule() {
		super("look");
		instance = this;
	}

	@Override
	public ModuleSettings defaults() {
		return new ModuleSettings(false, 0.5f, 0f);
	}

	@Override
	public boolean centered() {
		return true;
	}

	@Override
	public String hint() {
		return Tr.tr("hint.look");
	}

	@Override
	public boolean hasContent(Minecraft mc) {
		return target(mc, false) != null;
	}

	/** Nom du mod qui ajoute le bloc ou la créature (« Minecraft » pour le jeu de base) */
	private static String modName(String namespace) {
		return FabricLoader.getInstance().getModContainer(namespace).map(c -> c.getMetadata().getName()).orElse(namespace);
	}

	private static @Nullable ItemStack nonEmpty(ItemStack stack) {
		return stack.isEmpty() ? null : stack;
	}

	/** Auto-test : créature montrée comme si elle était visée (le relief peut cacher celle du test) */
	public static @Nullable Entity testTarget;

	private static @Nullable Target target(Minecraft mc, boolean preview) {
		Target t = null;
		if (testTarget != null && mc.level != null) return entity(mc, testTarget);
		if (mc.level != null && mc.player != null && mc.hitResult != null) {
			if (mc.hitResult instanceof BlockHitResult hit && mc.hitResult.getType() == HitResult.Type.BLOCK) t = block(mc, hit.getBlockPos());
			else if (mc.hitResult instanceof EntityHitResult hit) t = entity(mc, hit.getEntity());
		}
		if (t == null && preview) {
			// Pas d'objet sans partie chargée (composants non liés) : l'aperçu du menu principal n'a pas d'icône
			ItemStack icon = mc.level != null ? new ItemStack(Items.GRASS_BLOCK) : null;
			t = new Target(icon, I18n.get("block.minecraft.grass_block"), "Minecraft", Tr.tr("look.harvestable"), GREEN, -1);
		}
		return t;
	}

	private static @Nullable Target block(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		if (state.isAir()) return null;
		ItemStack icon = nonEmpty(new ItemStack(state.getBlock().asItem()));
		String name = state.getBlock().getName().getString();
		String source = modName(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());

		float progress = mc.gameMode != null && mc.gameMode.isDestroying() ? ((GameModeAccessor) mc.gameMode).getDestroyProgress() : 0;
		if (progress > 0) {
			return new Target(icon, name, source, Tr.tr("look.mining", Math.round(progress * 100)), YELLOW, progress);
		}
		if (state.getDestroySpeed(mc.level, pos) < 0) return new Target(icon, name, source, Tr.tr("look.unbreakable"), RED, -1);
		if (state.requiresCorrectToolForDrops()) {
			boolean ok = mc.player.hasCorrectToolForDrops(state);
			return new Target(icon, name, source, ok ? Tr.tr("look.harvestable") : Tr.tr("look.wrongTool"), ok ? GREEN : RED, -1);
		}
		return new Target(icon, name, source, null, 0, -1);
	}

	private static Target entity(Minecraft mc, Entity entity) {
		ItemStack icon;
		if (entity instanceof ItemEntity item) icon = item.getItem().copy();
		else if (entity instanceof Player) icon = new ItemStack(Items.PLAYER_HEAD);
		//#if MC >= 260000
		else icon = SpawnEggItem.byId(entity.getType()).map(ItemStack::new).orElse(null);
		//#else
		//$$ else {
		//$$ 	SpawnEggItem egg = SpawnEggItem.byId(entity.getType());
		//$$ 	icon = egg != null ? new ItemStack(egg) : null;
		//$$ }
		//#endif
		String name = entity.getDisplayName().getString();
		String source = modName(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace());
		if (entity instanceof LivingEntity living) {
			ModuleSettings s = AloriaHud.config().get(instance);
			float health = living.getHealth();
			float max = Math.max(1, living.getMaxHealth());
			List<Info> infos = new ArrayList<>();
			infos.add(new Info(String.format(Locale.ROOT, "❤ %s / %s", amount(health), amount(max)), RED));
			if (living instanceof AgeableMob mob) ageInfo(mc, mob, s, infos);
			LivingEntity model = s.entityModel ? living : null;
			return new Target(model != null ? null : icon, model, name, source, infos, Mth.clamp(health / max, 0, 1));
		}
		return new Target(icon, name, source, null, 0, -1);
	}

	/** Reproduction (animaux adultes) et croissance (bébés) : le temps restant n'est connu qu'en solo */
	private static void ageInfo(Minecraft mc, AgeableMob mob, ModuleSettings s, List<Info> infos) {
		if (mob.isBaby()) {
			if (!s.growthInfo) return;
			//#if MC >= 260000
			if (mob.isAgeLocked()) {
				infos.add(new Info(Tr.tr("look.ageLocked"), GOLD));
				return;
			}
			//#endif
			ServerInfo info = serverInfo(mc, mob);
			if (info != null && info.age() < 0) infos.add(new Info(Tr.tr("look.growIn", duration(-info.age())), YELLOW));
			else infos.add(new Info(Tr.tr("look.baby"), YELLOW));
		} else if (s.breedInfo && mob instanceof Animal) {
			ServerInfo info = serverInfo(mc, mob);
			if (info == null) return;
			if (info.age() > 0) infos.add(new Info(Tr.tr("look.breedIn", duration(info.age())), YELLOW));
			else if (info.inLove()) infos.add(new Info(Tr.tr("look.inLove"), PINK));
			else infos.add(new Info(Tr.tr("look.canBreed"), GREEN));
		}
	}

	/**
	 * Âge de la créature côté serveur (le client ne reçoit que « bébé ou adulte »). Lu sur le fil du serveur
	 * intégré, au plus toutes les 200 ms ; null sur un serveur multijoueur.
	 */
	private static @Nullable ServerInfo serverInfo(Minecraft mc, AgeableMob mob) {
		var server = mc.getSingleplayerServer();
		if (server == null || mc.level == null) return null;
		int id = mob.getId();
		ServerInfo info = serverInfo;
		if (!serverPending && (info == null || info.id() != id || System.currentTimeMillis() - info.at() > 200)) {
			serverPending = true;
			var dimension = mc.level.dimension();
			server.execute(() -> {
				try {
					var level = server.getLevel(dimension);
					Entity e = level == null ? null : level.getEntity(id);
					serverInfo = e instanceof AgeableMob m
						? new ServerInfo(id, m.getAge(), m instanceof Animal a && a.isInLove(), System.currentTimeMillis())
						: null;
				} finally {
					serverPending = false;
				}
			});
		}
		return info != null && info.id() == id ? info : null;
	}

	/** Ticks → « 4:05 » (ou « 1:02:30 ») */
	private static String duration(int ticks) {
		int seconds = (ticks + 19) / 20;
		int h = seconds / 3600;
		int m = seconds / 60 % 60;
		int sec = seconds % 60;
		return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
	}

	/** 20 → « 20 », 7.5 → « 7.5 » */
	private static String amount(float value) {
		float rounded = Math.round(value * 10) / 10f;
		return rounded == Math.floor(rounded) ? String.valueOf((int) rounded) : String.valueOf(rounded);
	}

	private static int textLeft(Target t) {
		return PAD + (t.model() != null ? MODEL_W + 5 : t.icon() != null ? ICON + 5 : 0);
	}

	@Override
	public int width(Minecraft mc, ModuleSettings s, boolean preview) {
		Target t = target(mc, preview);
		if (t == null) return MIN_WIDTH;
		int text = Math.max(Fonts.width(mc, s.font, t.name()), Fonts.width(mc, s.font, t.source()));
		for (Info info : t.infos()) text = Math.max(text, Fonts.width(mc, s.font, info.text()));
		return Math.max(MIN_WIDTH, textLeft(t) + text + PAD + 2);
	}

	@Override
	public int height(Minecraft mc, ModuleSettings s, boolean preview) {
		Target t = target(mc, preview);
		int lines = t == null ? 2 : 2 + t.infos().size();
		int bar = t != null && t.bar() >= 0 ? 5 : 0;
		int icon = t != null && t.model() != null ? MODEL_H : ICON;
		return Math.max(icon, lines * 10 - 1 + bar) + PAD * 2;
	}

	@Override
	public void draw(GuiGraphicsExtractor g, Minecraft mc, ModuleSettings s, boolean preview) {
		Target t = target(mc, preview);
		if (t == null) return;
		int w = width(mc, s, preview);
		int h = height(mc, s, preview);
		Draw.panel(g, 0, 0, w, h, s);
		if (t.model() != null) EntityIcon.draw(g, t.model(), PAD, (h - MODEL_H) / 2, MODEL_W, MODEL_H);
		else if (t.icon() != null) g.item(t.icon(), PAD, (h - ICON) / 2);

		int x = textLeft(t);
		int y = PAD;
		Fonts.draw(g, mc, s.font, t.name(), x, y, Theme.WHITE, s.shadow);
		y += 10;
		Fonts.draw(g, mc, s.font, t.source(), x, y, Draw.textColor(s), s.shadow);
		y += 10;
		// La barre (vie, minage) suit la première info, de sa couleur
		for (int i = 0; i < t.infos().size(); i++) {
			Info info = t.infos().get(i);
			Fonts.draw(g, mc, s.font, info.text(), x, y, info.color(), s.shadow);
			y += 10;
			if (i == 0 && t.bar() >= 0) {
				int barW = w - x - PAD;
				g.fill(x, y + 1, x + barW, y + 3, 0x50FFFFFF);
				g.fill(x, y + 1, x + Math.round(barW * t.bar()), y + 3, info.color());
				y += 5;
			}
		}
	}
}
