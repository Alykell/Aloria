package fr.alykell.aloria.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;

/**
 * « Précharger le pack du serveur » (case cochée dans le launcher, par serveur) : les packs d'un serveur (ItemsAdder,
 * Oraxen…) restent chargés après la déconnexion et sont chargés dès le lancement du jeu. Quand le serveur redemande des
 * packs déjà là (mêmes fichiers, donc même SHA-1), il reçoit « chargé » sans rechargement (voir ServerPacksMixin).
 * Tous les packs vus sur un même serveur sont gardés ensemble (ex. Lostgard : lobby puis skyblock, chacun retirant l'autre).
 * Le launcher passe les serveurs cochés par ALORIA_PRELOAD_PACKS (["adresse:port", …]), ceux dont les packs restent
 * aussi sur les autres serveurs et en solo par ALORIA_PRELOAD_EVERYWHERE, et le serveur rejoint dès le lancement par
 * ALORIA_PRELOAD_TARGET. Packs retenus dans config/aloria-server-packs.json, par serveur.
 */
public final class KeptServerPacks {
	public record Entry(UUID id, Path path) {}

	/** DownloadedPackSource (ServerPacksMixin) */
	public interface Preloader {
		void aloria$preload();
	}

	private static final class Saved {
		String last;
		Map<String, List<String[]>> servers = new LinkedHashMap<>();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Set<String> ENABLED = readKeys("ALORIA_PRELOAD_PACKS");
	private static final Set<String> EVERYWHERE = readKeys("ALORIA_PRELOAD_EVERYWHERE");
	private static final String TARGET = readTarget();

	/** Serveur auquel appartiennent les packs actuellement gardés (clé « adresse:port ») */
	public static String address;
	/** Packs du serveur actuellement chargés dans le jeu */
	public static List<Entry> active = List.of();
	/** Packs du serveur `address` (sans ceux d'un autre serveur chargés par-dessus) */
	public static List<Entry> owned = List.of();
	/** Serveur de la connexion en cours (clé « adresse:port »), null en solo */
	public static String connectingTo;

	private KeptServerPacks() {}

	private static Set<String> readKeys(String variable) {
		Set<String> set = new HashSet<>();
		String raw = System.getenv(variable);
		if (raw == null || raw.isBlank()) return set;
		try {
			JsonArray array = JsonParser.parseString(raw).getAsJsonArray();
			for (int i = 0; i < array.size(); i++) set.add(AutoLogin.key(array.get(i).getAsString()));
		} catch (Exception e) {
			AloriaHud.LOGGER.warn("{} illisible", variable, e);
		}
		return set;
	}

	private static String readTarget() {
		String raw = System.getenv("ALORIA_PRELOAD_TARGET");
		return raw == null || raw.isBlank() ? null : AutoLogin.key(raw);
	}

	/** Le joueur a coché « Précharger le pack du serveur » pour ce serveur dans le launcher */
	public static boolean enabledFor(String key) {
		return key != null && ENABLED.contains(key);
	}

	/** « Le garder aussi sur les autres serveurs et en solo » coché pour ce serveur */
	public static boolean keptEverywhere(String key) {
		return enabledFor(key) && EVERYWHERE.contains(key);
	}

	public static boolean samePath(Path a, Path b) {
		return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
	}

	/** Mêmes fichiers, dans le même ordre */
	public static boolean samePacks(List<Entry> a, List<Entry> b) {
		if (a.size() != b.size()) return false;
		for (int i = 0; i < a.size(); i++) {
			if (!samePath(a.get(i).path(), b.get(i).path())) return false;
		}
		return true;
	}

	/** Packs chargés venant d'un autre serveur que `address` */
	public static boolean hasForeign() {
		return active.stream().anyMatch(e -> owned.stream().noneMatch(o -> samePath(o.path(), e.path())));
	}

	/** Clic sur « Rejoindre » (ou lancement direct vers un serveur) : adresse telle que le joueur l'a tapée */
	public static void connecting(String ip) {
		connectingTo = ip == null || ip.isBlank() ? null : AutoLogin.key(ip);
	}

	/** Au démarrage du mod (avant le premier chargement des ressources du jeu) */
	public static void preload() {
		//#if MC >= 12003
		if (!ENABLED.isEmpty() && net.minecraft.client.Minecraft.getInstance().getDownloadedPackSource() instanceof Preloader p) p.aloria$preload();
		//#endif
	}

	public static boolean covers(List<Path> wanted) {
		if (active.isEmpty()) return false;
		for (Path p : wanted) {
			if (p == null || active.stream().noneMatch(e -> samePath(e.path(), p))) return false;
		}
		return true;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("aloria-server-packs.json");
	}

	private static Saved read() {
		try {
			Path f = file();
			if (Files.isRegularFile(f)) {
				Saved saved = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Saved.class);
				if (saved != null && saved.servers != null) return saved;
			}
		} catch (Exception e) {
			AloriaHud.LOGGER.warn("Packs des serveurs retenus illisibles", e);
		}
		return new Saved();
	}

	public static void save(String key, List<Entry> packs) {
		try {
			Saved saved = read();
			List<String[]> list = new ArrayList<>();
			for (Entry e : packs) list.add(new String[] { e.id().toString(), e.path().toAbsolutePath().toString() });
			saved.servers.put(key, list);
			saved.last = key;
			Files.writeString(file(), GSON.toJson(saved), StandardCharsets.UTF_8);
		} catch (Exception e) {
			AloriaHud.LOGGER.warn("Packs du serveur non enregistrés", e);
		}
	}

	/**
	 * Packs à charger au lancement : ceux du serveur rejoint directement s'il est coché, sinon ceux du dernier serveur
	 * coché où le joueur a joué. Liste vide si rien à précharger (ou un fichier a disparu du cache).
	 */
	public static List<Entry> loadSaved() {
		Saved saved = read();
		String key = enabledFor(TARGET) && saved.servers.containsKey(TARGET) ? TARGET : enabledFor(TARGET) ? null : saved.last;
		if (!enabledFor(key) || !saved.servers.containsKey(key)) return List.of();
		List<Entry> packs = new ArrayList<>();
		try {
			for (String[] p : saved.servers.get(key)) {
				Path path = Path.of(p[1]);
				if (!Files.isRegularFile(path)) return List.of(); // pack supprimé du cache : le serveur le renverra
				packs.add(new Entry(UUID.fromString(p[0]), path));
			}
		} catch (Exception e) {
			return List.of();
		}
		address = key;
		return packs;
	}
}
