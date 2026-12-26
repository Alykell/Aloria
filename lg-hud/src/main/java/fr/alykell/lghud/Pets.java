package fr.alykell.lghud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Familiers en expédition (3 au plus à la fois) et au repos dans la niniche (3 au plus), affichés par TopBar.
 * Expéditions : le chat donne chaque départ et sa durée ; le texte flottant ne donne que leur nombre et le premier retour.
 * Niniche : le texte flottant donne leur nombre et le dernier réveil. Gardé dans lg-hud/familiers-<joueur>.json.
 */
public final class Pets {
	private static final String TIME = "(\\d[\\dhms ]*)";
	private static final String START = "^\\P{IsLatin}*";
	private static final Pattern SENT = Pattern.compile(START + "(?:Votre familier|Vos familiers) .+ (?:part|partent ensemble|partent) en expédition vers .+ \\(" + TIME + "\\)");
	private static final Pattern COLLECTED = Pattern.compile(START + "Vous avez récupéré la récolte de ");
	private static final Pattern FASTER = Pattern.compile(START + "Le repos de .+ est maintenant 2x plus rapide");
	private static final Pattern AWAKE = Pattern.compile(START + "Votre familier est réveillé");
	private static final Pattern TRIPS_LEFT = Pattern.compile("^Expéditions? de (\\w+)\\n(\\d+) en cours • retour dans " + TIME + "$");
	private static final Pattern TRIPS_READY = Pattern.compile("^Récolte prête !\\nExpéditions? de (\\w+)$");
	private static final Pattern REST_LEFT = Pattern.compile("^Niniche de (\\w+)\\n(\\d+) au repos • " + TIME + "$");
	private static final Pattern REST_READY = Pattern.compile("^Repos terminé !\\nFamiliers? de (\\w+)$");
	private static final int MAX = 3;
	/** Le texte flottant met un moment à suivre un départ ou une récolte */
	private static final long SETTLE_MS = 5_000;
	private static final long FORGET_MS = 24 * 3600_000L;

	/** Heures de retour, dans l'ordre ; une heure passée = récolte à récupérer */
	private static final List<Long> TRIPS = new ArrayList<>();
	private static int resting;
	/** Heure du dernier réveil */
	private static long restEnd;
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

	/** Expéditions encore dehors */
	public static int tripsLeft() {
		long now = System.currentTimeMillis();
		return (int) TRIPS.stream().filter(end -> end > now).count();
	}

	public static boolean hasTrips() {
		return !TRIPS.isEmpty();
	}

	/** Secondes avant le retour de la dernière expédition, ou de la prochaine ; 0 = toutes rentrées */
	public static int tripsSeconds(boolean last) {
		long now = System.currentTimeMillis();
		var left = TRIPS.stream().mapToLong(end -> end - now).filter(ms -> ms > 0);
		return (int) (((last ? left.max() : left.min()).orElse(0) + 999) / 1000);
	}

	public static int resting() {
		return resting;
	}

	public static int restSeconds() {
		return (int) Math.max(0, (restEnd - System.currentTimeMillis() + 999) / 1000);
	}

	static void message(String text) {
		if (!LgHud.onLostgard()) return;
		long now = System.currentTimeMillis();
		Matcher m = SENT.matcher(text);
		if (m.find()) {
			if (TRIPS.size() >= MAX) TRIPS.removeFirst();
			TRIPS.add(now + Boosters.seconds(m.group(1)) * 1000L);
			tripsChanged = now;
			save();
		} else if (COLLECTED.matcher(text).find()) {
			if (!TRIPS.isEmpty()) TRIPS.removeFirst();
			tripsChanged = now;
			save();
		} else if (resting > 0 && FASTER.matcher(text).find()) {
			restEnd = now + restSeconds() * 500L;
			restChanged = now;
			save();
		} else if (resting > 0 && AWAKE.matcher(text).find()) {
			resting--;
			restChanged = now;
			save();
		}
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !LgHud.onLostgard()) return;
		if (!loaded) load(mc);
		if (++ticks % 20 != 0) return;
		long now = System.currentTimeMillis();
		if (TRIPS.removeIf(end -> now - end > FORGET_MS)) save();
		if (resting > 0 && now - restEnd > FORGET_MS) resting = 0;
		String player = mc.player.getGameProfile().name();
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
					TRIPS.add(now);
					save();
				}
			} else if ((m = REST_LEFT.matcher(text)).matches() && m.group(1).equals(player)) {
				rest = true;
				REST_SEEN.at(mc.level, entity.blockPosition());
				if (now - restChanged > SETTLE_MS / 2) restShown(Integer.parseInt(m.group(2)), m.group(3), now);
			} else if ((m = REST_READY.matcher(text)).matches() && m.group(1).equals(player)) {
				rest = true;
				REST_SEEN.at(mc.level, entity.blockPosition());
				if (now - restChanged > SETTLE_MS && (resting == 0 || restEnd > now)) {
					resting = Math.max(1, resting);
					restEnd = now;
					save();
				}
			}
		}
		if (TRIPS_SEEN.gone(mc, trips) && !TRIPS.isEmpty() && tripsLeft() == 0) {
			TRIPS.clear();
			save();
		}
		if (REST_SEEN.gone(mc, rest) && resting > 0 && restSeconds() == 0) {
			resting = 0;
			save();
		}
	}

	/** « 1h 43m » n'est précis qu'à la minute, « 12m 44s » à la seconde */
	private static long tolerance(String time) {
		return time.contains("s") ? 3_000 : 61_000;
	}

	private static void tripsShown(int count, String time, long now) {
		List<Long> out = new ArrayList<>(TRIPS.stream().filter(end -> end > now).toList());
		long first = now + Boosters.seconds(time) * 1000L;
		long tolerance = tolerance(time);
		if (out.size() == count && Math.abs(out.getFirst() - first) <= tolerance) return;
		// Le premier retour affiché fait foi : ce qui devait rentrer avant n'existe plus
		out.removeIf(end -> end < first - tolerance);
		if (out.stream().noneMatch(end -> Math.abs(end - first) <= tolerance)) {
			// C'est la première qui est recalée : les suivantes restent
			while (!out.isEmpty() && out.size() >= count) out.removeFirst();
			out.addFirst(first);
		}
		while (out.size() > count) out.removeLast();
		// Départs d'avant l'installation du mod : heure inconnue, au moins celle du premier retour
		while (out.size() < count) out.addFirst(first);
		TRIPS.removeIf(end -> end > now);
		TRIPS.addAll(out);
		Collections.sort(TRIPS);
		while (TRIPS.size() > MAX) TRIPS.removeFirst();
		save();
	}

	private static void restShown(int count, String time, long now) {
		long end = now + Boosters.seconds(time) * 1000L;
		if (resting == count && Math.abs(restEnd - end) <= tolerance(time)) return;
		resting = count;
		restEnd = end;
		save();
	}

	private static Path file(Minecraft mc) {
		return LgHud.folder().resolve("familiers-" + mc.player.getUUID() + ".json");
	}

	private static void save() {
		Collections.sort(TRIPS);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		JsonObject json = new JsonObject();
		JsonArray trips = new JsonArray();
		TRIPS.forEach(trips::add);
		json.add("trips", trips);
		json.addProperty("resting", resting);
		json.addProperty("restEnd", restEnd);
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
			json.getAsJsonArray("trips").forEach(end -> TRIPS.add(end.getAsLong()));
			resting = json.get("resting").getAsInt();
			restEnd = json.get("restEnd").getAsLong();
		} catch (IOException | RuntimeException e) {
			LgHud.LOGGER.warn("Familiers : fichier illisible, ignoré", e);
		}
	}

	/** Oublie tout et relit le fichier, comme au lancement du jeu (tests) */
	public static void restart() {
		TRIPS.clear();
		resting = 0;
		loaded = false;
	}
}
