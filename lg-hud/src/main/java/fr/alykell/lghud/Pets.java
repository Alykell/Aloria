package fr.alykell.lghud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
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
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Familiers en expédition (3 au plus à la fois) et au repos dans la niniche (3 au plus), affichés par TopBar.
 * Expéditions : le chat donne chaque départ et sa durée ; le texte flottant ne donne que leur nombre et le premier retour.
 * Niniche : son menu donne chaque familier et l'heure de son réveil ; le texte flottant, leur nombre et le dernier réveil. Gardé dans lg-hud/familiers-<joueur>.json.
 */
public final class Pets {
	private static final String TIME = "(\\d[\\dhms ]*)";
	private static final String START = "^\\P{IsLatin}*";
	private static final Pattern SENT = Pattern.compile(START + "(?:Votre familier|Vos familiers) (.+?) (?:part|partent ensemble|partent) en expédition vers (.+) \\(" + TIME + "\\)");
	private static final Pattern COLLECTED = Pattern.compile(START + "Vous avez récupéré la récolte de (.+?) !");
	private static final Pattern FASTER = Pattern.compile(START + "Le repos de .+ est maintenant 2x plus rapide");
	private static final Pattern AWAKE = Pattern.compile(START + "Votre familier est réveillé");
	private static final Pattern TRIPS_LEFT = Pattern.compile("^Expéditions? de (\\w+)\\n(\\d+) en cours • retour dans " + TIME + "$");
	private static final Pattern TRIPS_READY = Pattern.compile("^Récolte prête !\\nExpéditions? de (\\w+)$");
	private static final Pattern REST_LEFT = Pattern.compile("^Niniche de (\\w+)\\n(\\d+) au repos • " + TIME + "$");
	private static final Pattern REST_READY = Pattern.compile("^Repos terminé !\\nFamiliers? de (\\w+)$");
	private static final Pattern MENU_OWNER = Pattern.compile("Déposé par (\\w+)");
	private static final Pattern MENU_END = Pattern.compile("Repos terminé ?: *le (\\d+)/(\\d+) à (\\d+)h(\\d+)");
	/** Les heures des menus de Lostgard */
	private static final ZoneId SERVER_ZONE = ZoneId.of("Europe/Paris");
	private static final Pattern MENU_ENERGY = Pattern.compile("Énergie ?: *(\\d+)");
	private static final double FULL = 100;
	private static final int MAX = 3;
	/** Heure donnée à ce qu'on découvre déjà fini : assez ancienne pour ne pas être annoncé comme venant de finir */
	static final long READY_AGO_MS = 180_000;
	/** Le texte flottant met un moment à suivre un départ ou une récolte */
	private static final long SETTLE_MS = 5_000;
	private static final long FORGET_MS = 24 * 3600_000L;

	/** Expédition : heure de retour, familiers (« Griffor et Minhoue »), destination et icônes, vides si le mod n'a pas vu le départ */
	public record Trip(long end, String pets, String place, List<String> icons) {
		Trip(long end) {
			this(end, "", "", List.of());
		}
	}

	/** Familier au repos : heure de son réveil ; nom et icône vides, énergie à -1, tant que le menu de la niniche n'a pas été ouvert */
	public record Rest(long end, String name, String icon, double energy, long since) {
		Rest(long end) {
			this(end, "", "", -1, 0);
		}

		/** L'énergie monte régulièrement jusqu'à 100 au réveil ; -1 = inconnue */
		double energyAt(long now) {
			if (energy < 0 || now <= since) return energy;
			return now >= end ? FULL : energy + (FULL - energy) * (now - since) / (end - since);
		}

		Rest until(long newEnd, long now) {
			return new Rest(newEnd, name, icon, energyAt(now), now);
		}
	}

	/** Dans l'ordre des retours ; une heure passée = récolte à récupérer */
	private static final List<Trip> TRIPS = new ArrayList<>();
	private static final List<Rest> RESTS = new ArrayList<>();
	private static long tripsChanged;
	private static long restChanged;
	private static boolean loaded;
	private static int ticks;
	private static final Seen TRIPS_SEEN = new Seen();
	private static final Seen REST_SEEN = new Seen();

	/** Texte flottant vu dans ce monde : s'il disparaît alors qu'on est à côté et que tout est fini, tout a été récupéré */
	private static final class Seen {
		private Level level;
		private BlockPos pos;
		private int missing;

		void at(Level level, BlockPos pos) {
			this.level = level;
			this.pos = pos;
			missing = 0;
		}

		boolean gone(Minecraft mc, boolean found) {
			if (found || level != mc.level || pos.distToCenterSqr(mc.player.position()) > 6 * 6) {
				missing = 0;
				return false;
			}
			return ++missing >= 3;
		}
	}

	private Pets() {
	}

	public static List<Trip> trips() {
		return List.copyOf(TRIPS);
	}

	public static List<Rest> rests() {
		return List.copyOf(RESTS);
	}

	/** Expéditions encore dehors */
	public static int tripsLeft() {
		long now = System.currentTimeMillis();
		return (int) TRIPS.stream().filter(trip -> trip.end() > now).count();
	}

	public static boolean hasTrips() {
		return !TRIPS.isEmpty();
	}

	/** Secondes avant le retour de la dernière expédition, ou de la prochaine ; 0 = toutes rentrées */
	public static int tripsSeconds(boolean last) {
		long now = System.currentTimeMillis();
		var left = TRIPS.stream().mapToLong(trip -> trip.end() - now).filter(ms -> ms > 0);
		return (int) (((last ? left.max() : left.min()).orElse(0) + 999) / 1000);
	}

	public static int resting() {
		return RESTS.size();
	}

	/** Heure du dernier réveil */
	private static long restEnd() {
		return RESTS.isEmpty() ? 0 : RESTS.getLast().end();
	}

	public static int restSeconds() {
		return secondsTo(restEnd());
	}

	/** Secondes avant cette heure, 0 = passée */
	static int secondsTo(long end) {
		return (int) Math.max(0, (end - System.currentTimeMillis() + 999) / 1000);
	}

	static void message(String text) {
		if (!LgHud.onLostgard()) return;
		long now = System.currentTimeMillis();
		Matcher m = SENT.matcher(text);
		if (m.find()) {
			if (TRIPS.size() >= MAX) TRIPS.removeFirst();
			TRIPS.add(new Trip(now + Boosters.seconds(m.group(3)) * 1000L, m.group(1), m.group(2), icons(m.group(1))));
			tripsChanged = now;
			save();
		} else if ((m = COLLECTED.matcher(text)).find()) {
			collected(m.group(1), now);
			tripsChanged = now;
			save();
		} else if (!RESTS.isEmpty() && FASTER.matcher(text).find()) {
			RESTS.replaceAll(rest -> rest.end() <= now ? rest : rest.until(now + (rest.end() - now) / 2, now));
			restChanged = now;
			save();
		} else if (!RESTS.isEmpty() && AWAKE.matcher(text).find()) {
			// Le message ne dit pas lequel : le menu de la niniche, encore ouvert, corrige ensuite
			RESTS.removeFirst();
			restChanged = now;
			save();
		}
	}

	private static List<String> icons(String pets) {
		return Arrays.stream(pets.split(" et |, ")).map(PackItems::pet).filter(icon -> !icon.isEmpty()).toList();
	}

	/** Récolte récupérée : l'expédition rentrée de ce familier, sinon la première */
	private static void collected(String pet, long now) {
		for (Trip trip : TRIPS) {
			if (trip.end() > now || !List.of(trip.pets().split(" et |, ")).contains(pet)) continue;
			TRIPS.remove(trip);
			return;
		}
		if (!TRIPS.isEmpty()) TRIPS.removeFirst();
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !LgHud.onLostgard()) return;
		if (!loaded) load(mc);
		String player = mc.player.getGameProfile().name();
		if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) readMenu(screen, player);
		if (++ticks % 20 != 0) return;
		long now = System.currentTimeMillis();
		if (TRIPS.removeIf(trip -> now - trip.end() > FORGET_MS)) save();
		if (!RESTS.isEmpty() && now - restEnd() > FORGET_MS) RESTS.clear();
		boolean trips = false;
		boolean rest = false;
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (!(entity instanceof Display.TextDisplay display) || entity.distanceToSqr(mc.player) > 16 * 16) continue;
			String text = display.getText().getString();
			Matcher m;
			if ((m = TRIPS_LEFT.matcher(text)).matches() && m.group(1).equals(player)) {
				trips = true;
				TRIPS_SEEN.at(mc.level, entity.blockPosition());
				if (now - tripsChanged > SETTLE_MS) tripsShown(Integer.parseInt(m.group(2)), m.group(3), now);
			} else if ((m = TRIPS_READY.matcher(text)).matches() && m.group(1).equals(player)) {
				trips = true;
				TRIPS_SEEN.at(mc.level, entity.blockPosition());
				if (now - tripsChanged > SETTLE_MS && TRIPS.isEmpty()) {
					TRIPS.add(new Trip(now - READY_AGO_MS));
					save();
				}
			} else if ((m = REST_LEFT.matcher(text)).matches() && m.group(1).equals(player)) {
				rest = true;
				REST_SEEN.at(mc.level, entity.blockPosition());
				if (now - restChanged > SETTLE_MS / 2) restShown(Integer.parseInt(m.group(2)), m.group(3), now);
			} else if ((m = REST_READY.matcher(text)).matches() && m.group(1).equals(player)) {
				rest = true;
				REST_SEEN.at(mc.level, entity.blockPosition());
				if (now - restChanged > SETTLE_MS && (RESTS.isEmpty() || restEnd() > now)) {
					if (RESTS.isEmpty()) RESTS.add(new Rest(now - READY_AGO_MS));
					RESTS.replaceAll(r -> r.end() > now ? r.until(now, now) : r);
					save();
				}
			}
		}
		if (TRIPS_SEEN.gone(mc, trips) && !TRIPS.isEmpty() && tripsLeft() == 0) {
			TRIPS.clear();
			save();
		}
		if (REST_SEEN.gone(mc, rest) && !RESTS.isEmpty() && restSeconds() == 0) {
			RESTS.clear();
			save();
		}
	}

	/** « 1h 43m » n'est précis qu'à la minute, « 12m 44s » à la seconde */
	private static long tolerance(String time) {
		return time.contains("s") ? 3_000 : 61_000;
	}

	private static void tripsShown(int count, String time, long now) {
		long first = now + Boosters.seconds(time) * 1000L;
		long tolerance = tolerance(time);
		// À quelques secondes près, celle que nous croyons rentrée est celle que le serveur dit sur le point de rentrer
		long out = first - now <= tolerance ? now - tolerance : now;
		List<Trip> trips = new ArrayList<>(TRIPS.stream().filter(trip -> trip.end() > out).toList());
		if (trips.size() == count && Math.abs(trips.getFirst().end() - first) <= tolerance) return;
		// Le premier retour affiché fait foi : ce qui devait rentrer avant n'existe plus
		Trip before = null;
		while (!trips.isEmpty() && trips.getFirst().end() < first - tolerance) before = trips.removeFirst();
		if (trips.stream().noneMatch(trip -> Math.abs(trip.end() - first) <= tolerance)) {
			// C'est la première qui est recalée : les suivantes restent
			while (!trips.isEmpty() && trips.size() >= count) before = trips.removeFirst();
			trips.addFirst(before == null ? new Trip(first) : new Trip(first, before.pets(), before.place(), before.icons()));
		}
		while (trips.size() > count) trips.removeLast();
		// Départs d'avant l'installation du mod : heure inconnue, au moins celle du premier retour
		while (trips.size() < count) trips.addFirst(new Trip(first));
		TRIPS.removeIf(trip -> trip.end() > out);
		TRIPS.addAll(trips);
		sort();
		while (TRIPS.size() > MAX) TRIPS.removeFirst();
		save();
	}

	private static void restShown(int count, String time, long now) {
		long end = now + Boosters.seconds(time) * 1000L;
		if (RESTS.size() == count && Math.abs(restEnd() - end) <= tolerance(time)) return;
		while (RESTS.size() > count) RESTS.removeFirst();
		// Le dernier réveil affiché fait foi : aucun autre n'est après
		if (!RESTS.isEmpty()) RESTS.add(RESTS.removeLast().until(end, now));
		RESTS.replaceAll(rest -> rest.end() > end ? rest.until(end, now) : rest);
		while (RESTS.size() < count) RESTS.add(new Rest(end));
		save();
	}

	/** Menu de la niniche : le nom de chaque familier et l'heure de son réveil, à la minute près */
	private static void readMenu(AbstractContainerScreen<?> screen, String player) {
		long now = System.currentTimeMillis();
		// Juste après un réveil ou une accélération, le menu n'est pas encore à jour
		if (now - restChanged < SETTLE_MS / 2) return;
		boolean kennel = false;
		List<Rest> known = new ArrayList<>(RESTS);
		List<Rest> found = new ArrayList<>();
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container instanceof Inventory || !slot.hasItem()) continue;
			ItemStack stack = slot.getItem();
			String name = stack.getHoverName().getString().strip();
			if (name.equals("Booster le repos x2")) kennel = true;
			boolean ours = false;
			long end = 0;
			int energy = -1;
			for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
				String text = line.getString();
				Matcher m = MENU_OWNER.matcher(text);
				if (m.find()) ours = m.group(1).equals(player);
				m = MENU_END.matcher(text);
				if (m.find()) end = date(m, now);
				m = MENU_ENERGY.matcher(text);
				if (m.find()) energy = Integer.parseInt(m.group(1));
			}
			if (!ours) continue;
			String pet = name.replaceFirst(" *\\([^)]*\\)$", "");
			// Le texte flottant est plus précis : une heure déjà connue à la minute près est gardée
			Rest same = null;
			for (Rest rest : known) if (rest.name().equals(pet) && near(rest.end(), end, now)) same = rest;
			if (same == null) for (Rest rest : known) if (rest.name().isEmpty() && near(rest.end(), end, now)) same = rest;
			known.remove(same);
			if (same != null && same.name().equals(pet) && Math.abs(same.energyAt(now) - energy) <= 2) {
				found.add(same);
				continue;
			}
			String id = Boosters.itemId(stack);
			String icon = id == null ? "" : id.substring(id.indexOf(':') + 1);
			found.add(new Rest(same != null ? same.end() : end == 0 ? now - READY_AGO_MS : end, pet, PackItems.isPet(icon) ? icon : PackItems.pet(pet), energy, now));
		}
		// Aucun familier à nous : niniche d'un autre joueur, ou vide (le texte flottant s'en occupe)
		if (!kennel || found.isEmpty()) return;
		found.sort(Comparator.comparingLong(Rest::end));
		if (found.equals(RESTS)) return;
		RESTS.clear();
		RESTS.addAll(found);
		save();
	}

	/** Heure absente du menu (0) : repos fini */
	private static boolean near(long known, long shown, long now) {
		return shown == 0 ? known <= now : Math.abs(known - shown) <= 61_000;
	}

	/** « 22/12 à 23h00 », sans l'année : celle qui tombe le plus près d'aujourd'hui */
	private static long date(Matcher m, long now) {
		int year = Instant.ofEpochMilli(now).atZone(SERVER_ZONE).getYear();
		long best = 0;
		for (int y = year - 1; y <= year + 1; y++) {
			try {
				long at = LocalDateTime.of(y, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)))
					.atZone(SERVER_ZONE).toInstant().toEpochMilli();
				if (Math.abs(at - now) < Math.abs(best - now)) best = at;
			} catch (DateTimeException e) {
				// 29 février d'une autre année
			}
		}
		return best;
	}

	private static void sort() {
		TRIPS.sort(Comparator.comparingLong(Trip::end));
		RESTS.sort(Comparator.comparingLong(Rest::end));
	}

	private static Path file(Minecraft mc) {
		return LgHud.folder().resolve("familiers-" + mc.player.getUUID() + ".json");
	}

	private static void save() {
		sort();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		JsonObject json = new JsonObject();
		JsonArray trips = new JsonArray();
		for (Trip trip : TRIPS) {
			JsonObject one = new JsonObject();
			one.addProperty("end", trip.end());
			one.addProperty("pets", trip.pets());
			one.addProperty("place", trip.place());
			one.addProperty("icons", String.join(" ", trip.icons()));
			trips.add(one);
		}
		json.add("trips", trips);
		JsonArray rests = new JsonArray();
		for (Rest rest : RESTS) {
			JsonObject one = new JsonObject();
			one.addProperty("end", rest.end());
			one.addProperty("name", rest.name());
			one.addProperty("icon", rest.icon());
			one.addProperty("energy", rest.energy());
			one.addProperty("since", rest.since());
			rests.add(one);
		}
		json.add("rests", rests);
		try {
			Files.createDirectories(LgHud.folder());
			Files.writeString(file(mc), json.toString(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LgHud.LOGGER.warn("Familiers : enregistrement impossible", e);
		}
	}

	private static void load(Minecraft mc) {
		loaded = true;
		if (!Files.exists(file(mc))) return;
		try {
			JsonObject json = JsonParser.parseString(Files.readString(file(mc), StandardCharsets.UTF_8)).getAsJsonObject();
			for (JsonElement trip : json.getAsJsonArray("trips")) {
				// Avant le panneau Familiers : seulement l'heure
				if (trip.isJsonPrimitive()) {
					TRIPS.add(new Trip(trip.getAsLong()));
					continue;
				}
				JsonObject one = trip.getAsJsonObject();
				List<String> icons = one.has("icons") ? Arrays.stream(one.get("icons").getAsString().split(" ")).filter(PackItems::isPet).toList() : icons(one.get("pets").getAsString());
				TRIPS.add(new Trip(one.get("end").getAsLong(), one.get("pets").getAsString(), one.get("place").getAsString(), icons));
			}
			if (json.has("rests")) {
				for (JsonElement rest : json.getAsJsonArray("rests")) {
					JsonObject one = rest.getAsJsonObject();
					String name = one.get("name").getAsString();
					boolean full = one.has("icon");
					RESTS.add(new Rest(one.get("end").getAsLong(), name, full ? one.get("icon").getAsString() : PackItems.pet(name),
						full ? one.get("energy").getAsDouble() : -1, full ? one.get("since").getAsLong() : 0));
				}
			} else {
				for (int i = json.get("resting").getAsInt(); i > 0; i--) RESTS.add(new Rest(json.get("restEnd").getAsLong()));
			}
			sort();
		} catch (IOException | RuntimeException e) {
			LgHud.LOGGER.warn("Familiers : fichier illisible, ignoré", e);
		}
	}

	/** Oublie tout et relit le fichier, comme au lancement du jeu (tests) */
	public static void restart() {
		TRIPS.clear();
		RESTS.clear();
		loaded = false;
	}
}
