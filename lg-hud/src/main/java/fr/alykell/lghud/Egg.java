package fr.alykell.lghud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Œuf de familier en train d'éclore dans l'inkubatar (un seul à la fois), affiché par TopBar.
 * Départ : message du chat. Recalé par le menu de l'inkubatar (qui donne aussi l'objet) et par le texte flottant au-dessus du bloc.
 * Gardé dans lg-hud/oeuf-<joueur>.json.
 */
public final class Egg {
	private static final String TIME = "(\\d[\\dhms ]*)";
	/** Un message du serveur commence par une image ; celui d'un joueur, par son pseudo */
	private static final String START = "^\\P{IsLatin}*";
	private static final Pattern STARTED = Pattern.compile(START + "L'éclosion de .+ commence ! Temps estimé : " + TIME);
	private static final Pattern FASTER = Pattern.compile(START + "L'éclosion est maintenant 2x plus rapide");
	private static final Pattern MENU_OWNER = Pattern.compile("Lancée par (\\w+) le ");
	private static final Pattern MENU_LEFT = Pattern.compile("Éclosion dans : " + TIME);
	private static final Pattern FLOATING_LEFT = Pattern.compile("^Éclosion de (\\w+)\\n" + TIME + "$");
	private static final Pattern FLOATING_READY = Pattern.compile("^Prêt à éclore !\\nFamilier de (\\w+)$");
	/** L'œuf posé dans le nid juste avant le message de départ */
	private static final long NEST_MS = 60_000;
	/** Un œuf prêt que plus rien ne confirme (récupéré par un autre membre de l'île…) finit par disparaître */
	private static final long FORGET_MS = 24 * 3600_000L;

	private static ItemStack icon = ItemStack.EMPTY;
	/** Heure de l'éclosion, 0 = pas d'œuf */
	private static long end;
	private static ItemStack nest = ItemStack.EMPTY;
	private static long nestAt;
	private static boolean loaded;
	private static int ticks;
	/** Texte flottant de notre œuf vu dans ce monde : s'il disparaît alors qu'on est à côté, l'œuf a été récupéré */
	private static Level seenIn;
	private static BlockPos seenAt;
	private static int missing;

	private Egg() {
	}

	/** Objet à dessiner, vide si aucun œuf n'éclot */
	public static ItemStack icon() {
		if (end == 0 || !LgHud.onLostgard()) return ItemStack.EMPTY;
		return icon;
	}

	/** Secondes restantes, 0 = prêt */
	public static int seconds() {
		return (int) Math.max(0, (end - System.currentTimeMillis() + 999) / 1000);
	}

	static void message(String text) {
		if (!LgHud.onLostgard()) return;
		Matcher m = STARTED.matcher(text);
		if (m.find()) {
			boolean known = System.currentTimeMillis() - nestAt < NEST_MS && !nest.isEmpty();
			set(known ? nest : new ItemStack(Items.EGG), Boosters.seconds(m.group(1)));
			seenIn = null;
		} else if (end != 0 && FASTER.matcher(text).find()) {
			set(icon, seconds() / 2);
		}
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !LgHud.onLostgard()) return;
		if (!loaded) load(mc);
		if (end != 0 && System.currentTimeMillis() - end > FORGET_MS) clear();
		String player = mc.player.getGameProfile().name();
		if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) readMenu(screen, player);
		if (++ticks % 20 == 0) readFloating(mc, player);
	}

	private static void readMenu(AbstractContainerScreen<?> screen, String player) {
		boolean inkubatar = false;
		boolean egg = false;
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container instanceof Inventory || !slot.hasItem()) continue;
			ItemStack stack = slot.getItem();
			if (stack.getHoverName().getString().equals("Nid de l'oeuf")) inkubatar = true;
			String id = Boosters.itemId(stack);
			if (id == null || !id.endsWith("_egg")) continue;
			egg = true;
			String owner = null;
			int left = -1;
			for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
				String text = line.getString();
				Matcher m = MENU_OWNER.matcher(text);
				if (m.find()) owner = m.group(1);
				m = MENU_LEFT.matcher(text);
				if (m.find()) left = Boosters.seconds(m.group(1));
			}
			if (owner == null) {
				nest = stack.copyWithCount(1);
				nestAt = System.currentTimeMillis();
			} else if (owner.equals(player)) {
				adjust(stack, Math.max(0, left));
			}
		}
		// Nid vide alors que notre œuf était prêt : il a été récupéré
		if (inkubatar && !egg && end != 0 && seconds() == 0) clear();
	}

	private static void readFloating(Minecraft mc, String player) {
		boolean found = false;
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (!(entity instanceof Display.TextDisplay display) || entity.distanceToSqr(mc.player) > 16 * 16) continue;
			String text = display.getText().getString();
			Matcher m = FLOATING_LEFT.matcher(text);
			int left = 0;
			if (m.matches()) {
				left = Boosters.seconds(m.group(2));
			} else {
				m = FLOATING_READY.matcher(text);
				if (!m.matches()) continue;
			}
			if (!m.group(1).equals(player)) continue;
			found = true;
			seenIn = mc.level;
			seenAt = entity.blockPosition();
			adjust(end == 0 ? new ItemStack(Items.EGG) : icon, left);
		}
		if (found || end == 0 || seconds() > 0 || seenIn != mc.level || seenAt.distToCenterSqr(mc.player.position()) > 6 * 6) {
			missing = 0;
		} else if (++missing >= 3) {
			clear();
		}
	}

	/** Le serveur n'affiche que des secondes entières : on ne recale que sur un vrai écart */
	private static void adjust(ItemStack stack, int left) {
		boolean same = end != 0 && ItemStack.isSameItem(icon, stack) && java.util.Objects.equals(Boosters.itemId(icon), Boosters.itemId(stack));
		if (!same || Math.abs(seconds() - left) > 2) set(stack, left);
	}

	private static void set(ItemStack stack, int left) {
		icon = stack.copyWithCount(1);
		end = System.currentTimeMillis() + left * 1000L;
		save();
	}

	private static void clear() {
		end = 0;
		icon = ItemStack.EMPTY;
		seenIn = null;
		missing = 0;
		save();
	}

	private static Path file(Minecraft mc) {
		return LgHud.folder().resolve("oeuf-" + mc.player.getUUID() + ".json");
	}

	private static void save() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		try {
			if (end == 0) {
				Files.deleteIfExists(file(mc));
				return;
			}
			JsonObject json = new JsonObject();
			json.addProperty("end", end);
			ItemStack.CODEC.encodeStart(Boosters.ops(mc), icon).ifSuccess(item -> json.add("icon", item));
			Files.createDirectories(LgHud.folder());
			Files.writeString(file(mc), json.toString(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LgHud.LOGGER.warn("Œuf : enregistrement impossible", e);
		}
	}

	private static void load(Minecraft mc) {
		loaded = true;
		if (!Files.exists(file(mc))) return;
		try {
			JsonObject json = JsonParser.parseString(Files.readString(file(mc), StandardCharsets.UTF_8)).getAsJsonObject();
			end = json.get("end").getAsLong();
			icon = ItemStack.CODEC.parse(Boosters.ops(mc), json.get("icon")).result().orElseGet(() -> new ItemStack(Items.EGG));
		} catch (IOException | RuntimeException e) {
			end = 0;
			LgHud.LOGGER.warn("Œuf : fichier illisible, ignoré", e);
		}
	}

	/** Oublie tout et relit le fichier, comme au lancement du jeu (tests) */
	public static void restart() {
		end = 0;
		icon = ItemStack.EMPTY;
		nest = ItemStack.EMPTY;
		seenIn = null;
		loaded = false;
	}
}
