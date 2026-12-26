package fr.alykell.lghud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Boosters de Lostgard (salade de feunuf, XP métier, loots…) affichés par BoosterHud avec la texture de l'objet.
 * Départ : message du chat après avoir mangé ou bu l'objet. Le menu /boosters, dès qu'il est ouvert, donne la liste exacte.
 * Le temps s'écoule aussi hors ligne : les heures de fin sont gardées dans lg-hud/boosters-<joueur>.json.
 */
public final class Boosters {
	private static final String TIME = "(\\d[\\dhms: ]*)";
	/** « Vous venez de manger une salade de feunuf de +1 XP … pendant 05:00 ! (/boosters) » */
	private static final Pattern STARTED = Pattern.compile("Vous venez .* pendant " + TIME + "! \\(/boosters\\)");
	/** « Vous avez déjà une salade de feunuf active pendant encore 04:14 ! (/boosters) » */
	private static final Pattern ALREADY = Pattern.compile("Vous avez déjà .* pendant encore " + TIME + "! \\(/boosters\\)");
	private static final Pattern LEFT = Pattern.compile("^Temps restant : " + TIME + "$");
	private static final Pattern UNIT = Pattern.compile("(\\d+)\\s*([hms])");
	/** « +13.43% » ou « +1 XP », dans le message comme dans le menu */
	private static final Pattern BONUS = Pattern.compile("\\+\\d+(?:[.,]\\d+)?(?: ?%| XP)");
	/** Le message suit de peu la fin de l'utilisation de l'objet */
	private static final long USE_MS = 3_000;

	/** Booster à afficher : objet, nom, bonus (« +33% », ou vide), secondes restantes */
	public record Active(ItemStack icon, String name, String detail, int seconds) {
	}

	private record Booster(ItemStack icon, String name, String bonus, long end) {
	}

	/** Par identifiant ItemsAdder (« myitems:feunuf_salad »), dans l'ordre d'activation */
	private static final Map<String, Booster> ACTIVE = new LinkedHashMap<>();
	private static ItemStack used = ItemStack.EMPTY;
	private static long usedAt;
	private static boolean loaded;

	private Boosters() {
	}

	public static List<Active> active() {
		if (ACTIVE.isEmpty() || !Options.get().boosters || !LgHud.onLostgard()) return List.of();
		long now = System.currentTimeMillis();
		ACTIVE.values().removeIf(b -> b.end() <= now);
		List<Active> list = new ArrayList<>();
		for (Booster b : ACTIVE.values()) list.add(new Active(b.icon(), b.name(), b.bonus(), (int) ((b.end() - now + 999) / 1000)));
		return list;
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !LgHud.onLostgard()) return;
		if (!loaded) load(mc);
		if (mc.player.isUsingItem()) {
			used = mc.player.getUseItem().copy();
			usedAt = System.currentTimeMillis();
		}
		if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) readMenu(screen);
	}

	static void message(String text) {
		if (!LgHud.onLostgard()) return;
		Matcher m = STARTED.matcher(text);
		if (!m.find()) {
			m = ALREADY.matcher(text);
			if (!m.find()) return;
		}
		String id = itemId(used);
		int seconds = seconds(m.group(1));
		if (id == null || seconds <= 0 || System.currentTimeMillis() - usedAt > USE_MS) return;
		// « Vous avez déjà… » ne redonne pas le bonus : celui qu'on connaît reste
		String bonus = bonus(text);
		if (bonus.isEmpty() && ACTIVE.containsKey(id)) bonus = ACTIVE.get(id).bonus();
		put(id, used, bonus, seconds);
	}

	/** Menu /boosters : chaque booster actif y a une ligne « Temps restant : 04:50 » */
	private static void readMenu(AbstractContainerScreen<?> screen) {
		Map<String, Integer> left = new LinkedHashMap<>();
		Map<String, String> bonuses = new LinkedHashMap<>();
		Map<String, ItemStack> stacks = new LinkedHashMap<>();
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container instanceof Inventory || !slot.hasItem()) continue;
			String id = itemId(slot.getItem());
			if (id == null) continue;
			String bonus = null;
			int seconds = 0;
			for (Component line : slot.getItem().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
				String text = line.getString().trim();
				Matcher m = LEFT.matcher(text);
				if (m.find()) seconds = seconds(m.group(1));
				else if (text.startsWith("Bonus :")) bonus = bonus(text);
			}
			if (bonus == null || seconds <= 0) continue;
			left.put(id, seconds);
			bonuses.put(id, bonus);
			stacks.put(id, slot.getItem());
		}
		if (left.isEmpty()) return;
		if (ACTIVE.keySet().retainAll(left.keySet())) save();
		left.forEach((id, seconds) -> {
			// Le menu ne change qu'une fois par seconde : on ne recale que sur un vrai écart, sinon le temps sautille
			Booster known = ACTIVE.get(id);
			long end = System.currentTimeMillis() + seconds * 1000L;
			if (known == null || !known.bonus().equals(bonuses.get(id)) || Math.abs(known.end() - end) > 2_000) {
				put(id, stacks.get(id), bonuses.get(id), seconds);
			}
		});
	}

	private static String bonus(String text) {
		Matcher m = BONUS.matcher(text);
		return m.find() ? m.group() : "";
	}

	/**
	 * Noms raccourcis : « Booster d'XP métier • Mineur » → « Booster Mineur », sans métier → « Booster XP global »,
	 * « Booster de loots • Mineur » → « Booster loots Mineur » (à ne pas confondre avec celui d'XP). Les autres restent tels quels.
	 */
	static String shortName(String name) {
		String[] parts = name.trim().split("\\s*•\\s*", 2);
		if (parts[0].equals("Booster d'XP métier")) return parts.length > 1 ? "Booster " + parts[1] : "Booster XP global";
		if (parts[0].equals("Booster de loots") && parts.length > 1) return "Booster loots " + parts[1];
		return name;
	}

	private static void put(String id, ItemStack stack, String bonus, int seconds) {
		ACTIVE.put(id, new Booster(stack.copyWithCount(1), shortName(stack.getHoverName().getString()), bonus, System.currentTimeMillis() + seconds * 1000L));
		save();
	}

	private static Path file(Minecraft mc) {
		return LgHud.folder().resolve("boosters-" + mc.player.getUUID() + ".json");
	}

	static DynamicOps<JsonElement> ops(Minecraft mc) {
		return mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
	}

	private static void save() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		JsonObject json = new JsonObject();
		ACTIVE.forEach((id, b) -> ItemStack.CODEC.encodeStart(ops(mc), b.icon()).ifSuccess(icon -> {
			JsonObject booster = new JsonObject();
			booster.addProperty("name", b.name());
			booster.addProperty("bonus", b.bonus());
			booster.addProperty("end", b.end());
			booster.add("icon", icon);
			json.add(id, booster);
		}));
		try {
			Files.createDirectories(LgHud.folder());
			Files.writeString(file(mc), json.toString(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LgHud.LOGGER.warn("Boosters : enregistrement impossible", e);
		}
	}

	/** Boosters de la partie d'avant qui ne sont pas encore finis */
	private static void load(Minecraft mc) {
		loaded = true;
		if (!Files.exists(file(mc))) return;
		try {
			JsonObject json = JsonParser.parseString(Files.readString(file(mc), StandardCharsets.UTF_8)).getAsJsonObject();
			for (String id : json.keySet()) {
				JsonObject b = json.getAsJsonObject(id);
				long end = b.get("end").getAsLong();
				String name = b.get("name").getAsString();
				String bonus = b.get("bonus").getAsString();
				if (end <= System.currentTimeMillis()) continue;
				ItemStack.CODEC.parse(ops(mc), b.get("icon")).ifSuccess(icon -> ACTIVE.putIfAbsent(id, new Booster(icon, name, bonus, end)));
			}
		} catch (IOException | RuntimeException e) {
			LgHud.LOGGER.warn("Boosters : fichier illisible, ignoré", e);
		}
	}

	/** Oublie tout et relit le fichier, comme au lancement du jeu (tests) */
	public static void restart() {
		ACTIVE.clear();
		loaded = false;
	}

	/** Identifiant ItemsAdder de l'objet, ou null pour un objet ordinaire */
	static String itemId(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		var tag = data.copyTag().getCompoundOrEmpty("itemsadder");
		String id = tag.getStringOr("id", "");
		return id.isEmpty() ? null : tag.getStringOr("namespace", "") + ":" + id;
	}

	/** « 05:00 », « 1:05:00 » ou « 19m59s » en secondes ; 0 si illisible */
	static int seconds(String text) {
		int total = 0;
		if (text.contains(":")) {
			for (String part : text.trim().split(":")) {
				if (!part.matches("\\d+")) return 0;
				total = total * 60 + Integer.parseInt(part);
			}
			return total;
		}
		Matcher m = UNIT.matcher(text);
		while (m.find()) {
			total += Integer.parseInt(m.group(1)) * switch (m.group(2)) {
				case "h" -> 3600;
				case "m" -> 60;
				default -> 1;
			};
		}
		return total;
	}
}
