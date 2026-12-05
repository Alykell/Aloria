package fr.alykell.aloria.hud.module;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.Draw;
import fr.alykell.aloria.hud.G;
import fr.alykell.aloria.hud.Theme;
import fr.alykell.aloria.hud.Tr;
import fr.alykell.aloria.hud.config.ModuleSettings;
import fr.alykell.aloria.hud.mixin.InteractionManagerAccessor;
import net.minecraft.client.resource.language.I18n;
//#if FORGE
//#else
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
//#endif
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Bloc ou créature visé, façon Jade : icône, nom, mod d'origine et une info utile (récolte, minage, vie). */
public final class LookModule extends HudModule {
	private static final class Target {
		final ItemStack icon;
		/** Créature dessinée en 3D à la place de l'icône, ou null */
		final LivingEntity model;
		final String name;
		final String source;
		final List<Info> infos;
		/** Remplissage de la barre de 0 à 1, ou négatif s'il n'y a pas de barre */
		final float bar;

		Target(ItemStack icon, LivingEntity model, String name, String source, List<Info> infos, float bar) {
			this.icon = icon;
			this.model = model;
			this.name = name;
			this.source = source;
			this.infos = infos;
			this.bar = bar;
		}

		Target(ItemStack icon, String name, String source, String info, int infoColor, float bar) {
			this(icon, null, name, source, info == null ? Collections.<Info>emptyList() : Collections.singletonList(new Info(info, infoColor)), bar);
		}
	}

	private static final class Info {
		final String text;
		final int color;

		Info(String text, int color) {
			this.text = text;
			this.color = color;
		}
	}

	/** Ce que seul le serveur connaît (âge, amour), lu sur le serveur intégré en solo ou en LAN pour l'hôte */
	private static final class ServerInfo {
		final int id;
		final int age;
		final boolean inLove;
		final long at;

		ServerInfo(int id, int age, boolean inLove, long at) {
			this.id = id;
			this.age = age;
			this.inLove = inLove;
			this.at = at;
		}
	}

	private static volatile ServerInfo serverInfo;
	private static volatile boolean serverPending;
	/** Pour lire les réglages depuis les méthodes statiques */
	private static LookModule instance;

	private static final int PAD = 4;
	private static final int ICON = 16;
	private static final int MODEL_W = 26;
	private static final int MODEL_H = 30;
	private static final int MIN_WIDTH = 100;
	private static final int GREEN = 0xFF7BE495;
	private static final int YELLOW = 0xFFFFD166;
	private static final int RED = 0xFFFF6B6B;
	private static final int PINK = 0xFFFF8FC7;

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
	public boolean hasContent(MinecraftClient mc) {
		return target(mc, false) != null;
	}

	/** Nom du mod qui ajoute le bloc ou la créature (« Minecraft » pour le jeu de base) */
	private static String modName(String namespace) {
		if (namespace.equals("minecraft")) return "Minecraft";
		//#if FORGE
		//$$ for (net.minecraftforge.fml.common.ModContainer mod : net.minecraftforge.fml.common.Loader.instance().getModList()) {
		//$$ 	if (mod.getModId().equalsIgnoreCase(namespace)) return mod.getName();
		//$$ }
		//#else
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			if (mod.getMetadata().getId().equals(namespace)) return mod.getMetadata().getName();
		}
		//#endif
		return namespace;
	}

	/** Nom de ce qui est visé (auto-test) */
	public static String targetName(MinecraftClient mc) {
		Target t = target(mc, false);
		return t != null ? t.name : null;
	}

	/** Auto-test : créature montrée comme si elle était visée (le relief peut cacher celle du test) */
	public static Entity testTarget;

	private static Target target(MinecraftClient mc, boolean preview) {
		Target t = null;
		if (testTarget != null && mc.world != null) return entity(mc, testTarget);
		BlockHitResult hit = mc.result;
		if (mc.world != null && mc.player != null && hit != null) {
			if (hit.type == BlockHitResult.Type.BLOCK) t = block(mc, hit.getBlockPos());
			else if (hit.type == BlockHitResult.Type.ENTITY && hit.entity != null) t = entity(mc, hit.entity);
		}
		if (t == null && preview) {
			t = new Target(new ItemStack(Item.fromBlock(Blocks.GRASS)), I18n.translate("tile.grass.name"), "Minecraft", Tr.tr("look.harvestable"), GREEN, -1);
		}
		return t;
	}

	private static Target block(MinecraftClient mc, BlockPos pos) {
		Block block = mc.world.getBlockState(pos).getBlock();
		if (block == Blocks.AIR) return null;
		// Comme le clic molette : objet et variante (couleur, essence…) du bloc, ex. « Argile orange »
		Item item = block.getPickItem(mc.world, pos);
		ItemStack icon = item != null ? new ItemStack(item, 1, block.getMeta(mc.world, pos)) : null;
		String name = icon != null ? icon.getCustomName() : block.getTranslatedName();
		Identifier id = Block.REGISTRY.getIdentifier(block);
		String source = modName(id != null ? id.getNamespace() : "minecraft");

		float progress = mc.interactionManager != null && mc.interactionManager.isBreakingBlock()
			? ((InteractionManagerAccessor) mc.interactionManager).getCurrentBreakingProgress() : 0;
		if (progress > 0) {
			return new Target(icon, name, source, Tr.tr("look.mining", Math.round(progress * 100)), YELLOW, progress);
		}
		if (block.getStrength(mc.world, pos) < 0) return new Target(icon, name, source, Tr.tr("look.unbreakable"), RED, -1);
		// Yarn 1.8.9 : doesBlockMovement() vaut en réalité « pas besoin d'outil »
		if (!block.getMaterial().doesBlockMovement()) {
			boolean ok = mc.player.isUsingEffectiveTool(block);
			return new Target(icon, name, source, ok ? Tr.tr("look.harvestable") : Tr.tr("look.wrongTool"), ok ? GREEN : RED, -1);
		}
		return new Target(icon, name, source, null, 0, -1);
	}

	private static Target entity(MinecraftClient mc, Entity entity) {
		ItemStack icon = null;
		if (entity instanceof ItemEntity) {
			icon = ((ItemEntity) entity).getItemStack();
		} else if (entity instanceof PlayerEntity) {
			icon = new ItemStack(Items.SKULL, 1, 3);
		} else {
			int id = EntityType.getIdByEntity(entity);
			if (id > 0) icon = new ItemStack(Items.SPAWN_EGG, 1, id);
		}
		String name = entity.getName().asUnformattedString();
		if (entity instanceof LivingEntity) {
			LivingEntity living = (LivingEntity) entity;
			float health = living.getHealth();
			float max = Math.max(1, living.getMaxHealth());
			ModuleSettings s = AloriaHud.config().get(instance);
			List<Info> infos = new ArrayList<>();
			infos.add(new Info(String.format(Locale.ROOT, "❤ %s / %s", amount(health), amount(max)), RED));
			if (living instanceof PassiveEntity) ageInfo(mc, (PassiveEntity) living, s, infos);
			LivingEntity model = s.entityModel ? living : null;
			return new Target(model != null ? null : icon, model, name, "Minecraft", infos, Draw.clamp(health / max, 0f, 1f));
		}
		return new Target(icon, name, "Minecraft", null, 0, -1);
	}

	/** Reproduction (animaux adultes) et croissance (bébés) : le temps restant n'est connu qu'en solo */
	private static void ageInfo(MinecraftClient mc, PassiveEntity mob, ModuleSettings s, List<Info> infos) {
		if (mob.isBaby()) {
			if (!s.growthInfo) return;
			ServerInfo info = serverInfo(mc, mob);
			if (info != null && info.age < 0) infos.add(new Info(Tr.tr("look.growIn", duration(-info.age)), YELLOW));
			else infos.add(new Info(Tr.tr("look.baby"), YELLOW));
		} else if (s.breedInfo && mob instanceof AnimalEntity) {
			ServerInfo info = serverInfo(mc, mob);
			if (info == null) return;
			if (info.age > 0) infos.add(new Info(Tr.tr("look.breedIn", duration(info.age)), YELLOW));
			else if (info.inLove) infos.add(new Info(Tr.tr("look.inLove"), PINK));
			else infos.add(new Info(Tr.tr("look.canBreed"), GREEN));
		}
	}

	/**
	 * Âge de la créature côté serveur (le client ne reçoit que « bébé ou adulte »). Lu sur le fil du serveur
	 * intégré, au plus toutes les 200 ms ; null sur un serveur multijoueur.
	 */
	private static ServerInfo serverInfo(MinecraftClient mc, PassiveEntity mob) {
		final MinecraftServer server = mc.getServer();
		if (server == null || mc.world == null) return null;
		final int id = mob.getEntityId();
		ServerInfo info = serverInfo;
		if (!serverPending && (info == null || info.id != id || System.currentTimeMillis() - info.at > 200)) {
			serverPending = true;
			final int dimension = mc.world.dimension.getType();
			server.submit(() -> {
				try {
					ServerWorld world = server.getWorld(dimension);
					Entity e = world == null ? null : world.getEntityById(id);
					serverInfo = e instanceof PassiveEntity
						? new ServerInfo(id, ((PassiveEntity) e).age(), e instanceof AnimalEntity && ((AnimalEntity) e).isInLove(), System.currentTimeMillis())
						: null;
				} finally {
					serverPending = false;
				}
			});
		}
		return info != null && info.id == id ? info : null;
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
		return PAD + (t.model != null ? MODEL_W + 5 : t.icon != null ? ICON + 5 : 0);
	}

	@Override
	public int width(MinecraftClient mc, G g, ModuleSettings s, boolean preview) {
		Target t = target(mc, preview);
		if (t == null) return MIN_WIDTH;
		int text = Math.max(g.textWidth(t.name), g.textWidth(t.source));
		for (Info info : t.infos) text = Math.max(text, g.textWidth(info.text));
		return Math.max(MIN_WIDTH, textLeft(t) + text + PAD + 2);
	}

	@Override
	public int height(MinecraftClient mc, G g, ModuleSettings s, boolean preview) {
		Target t = target(mc, preview);
		int lines = t == null ? 2 : 2 + t.infos.size();
		int bar = t != null && t.bar >= 0 ? 5 : 0;
		int icon = t != null && t.model != null ? MODEL_H : ICON;
		return Math.max(icon, lines * 10 - 1 + bar) + PAD * 2;
	}

	@Override
	public void draw(G g, MinecraftClient mc, ModuleSettings s, boolean preview) {
		Target t = target(mc, preview);
		if (t == null) return;
		int w = width(mc, g, s, preview);
		int h = height(mc, g, s, preview);
		Draw.panel(g, 0, 0, w, h, s);
		if (t.model == null && t.icon != null) g.item(t.icon, PAD, (h - ICON) / 2);

		int x = textLeft(t);
		int y = PAD;
		g.text(t.name, x, y, Theme.WHITE, s.shadow);
		y += 10;
		g.text(t.source, x, y, Draw.textColor(s), s.shadow);
		y += 10;
		// La barre (vie, minage) suit la première info, de sa couleur
		for (int i = 0; i < t.infos.size(); i++) {
			Info info = t.infos.get(i);
			g.text(info.text, x, y, info.color, s.shadow);
			y += 10;
			if (i == 0 && t.bar >= 0) {
				int barW = w - x - PAD;
				g.fill(x, y + 1, x + barW, y + 3, 0x50FFFFFF);
				g.fill(x, y + 1, x + Math.round(barW * t.bar), y + 3, info.color);
				y += 5;
			}
		}
		// En dernier : le rendu d'entité de la 1.8.9 dérange ce qui est dessiné après lui
		if (t.model != null) g.entity(t.model, PAD, (h - MODEL_H) / 2, MODEL_W, MODEL_H);
	}
}
