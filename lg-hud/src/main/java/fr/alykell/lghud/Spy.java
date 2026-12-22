package fr.alykell.lghud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import fr.alykell.lghud.mixin.BossOverlayAccessor;
import fr.alykell.lghud.mixin.HudAccessor;
import fr.alykell.lghud.mixin.TabAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Mode espion : note dans lg-hud/espion-<date>.txt ce que le serveur envoie déjà au jeu (rien n'est envoyé nulle part).
 * Un même texte dont seuls les chiffres changent (compte à rebours) n'est renoté que toutes les 10 secondes.
 */
public final class Spy {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final long REPEAT_MS = 10_000;
	private static final long MAX_CHARS = 20_000_000;

	/** Éteint par défaut (/lgespion) : le fichier contient tout le chat */
	private static boolean enabled = Boolean.getBoolean("lghud.espion");
	private static BufferedWriter out;
	private static long written;
	private static int ticks;
	private static String using = "";
	/** Dernier texte noté par source */
	private static final Map<String, String> last = new HashMap<>();
	/** Heure de la dernière note, par source et texte sans ses chiffres */
	private static final Map<String, Long> seen = new HashMap<>();

	private Spy() {
	}

	public static Path folder() {
		return FabricLoader.getInstance().getGameDir().resolve("lg-hud");
	}

	static String toggle() {
		enabled = !enabled;
		if (!enabled) stop();
		return enabled ? "LG-HUD : espion activé" : "LG-HUD : espion arrêté";
	}

	static void stop() {
		if (out != null) {
			try {
				out.close();
			} catch (IOException e) {
				LgHud.LOGGER.warn("Espion : fermeture du fichier impossible", e);
			}
		}
		out = null;
		last.clear();
		seen.clear();
		using = "";
	}

	private static boolean ready(Minecraft mc) {
		if (!enabled || mc.player == null || mc.level == null || !LgHud.onLostgard()) return false;
		if (out != null) return true;
		try {
			Files.createDirectories(folder());
			String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"));
			out = Files.newBufferedWriter(folder().resolve("espion-" + date + ".txt"), StandardCharsets.UTF_8);
			written = 0;
			mc.gui.hud.getChat().addClientSystemMessage(Component.literal("LG-HUD : espion actif (/lgespion pour l'arrêter)"));
			return true;
		} catch (IOException e) {
			LgHud.LOGGER.error("Espion : fichier impossible à créer", e);
			enabled = false;
			return false;
		}
	}

	static void message(Component message, boolean overlay) {
		Minecraft mc = Minecraft.getInstance();
		if (!ready(mc)) return;
		// La barre d'action est relevée par tick() : elle peut être renvoyée 20 fois par seconde
		if (!overlay) write("CHAT", describe(mc, message));
	}

	static void tick(Minecraft mc) {
		if (!ready(mc)) return;
		ticks++;
		consumed(mc);
		// Un menu ou une barre d'action peuvent passer vite : 4 fois par seconde
		if (ticks % 5 == 0) {
			HudAccessor hud = (HudAccessor) mc.gui.hud;
			text(mc, "BARRE D'ACTION", hud.lghud$actionBar());
			text(mc, "TITRE", hud.lghud$title());
			text(mc, "SOUS-TITRE", hud.lghud$subtitle());
			menu(mc);
		}
		if (ticks % 20 == 0) {
			scoreboard(mc);
			TabAccessor tab = (TabAccessor) mc.gui.hud.getTabList();
			text(mc, "TAB HAUT", tab.lghud$header());
			text(mc, "TAB BAS", tab.lghud$footer());
			bossBars(mc);
			holograms(mc);
			effects(mc);
			inventory(mc);
			flush();
		}
	}

	/** Objet mangé, bu ou utilisé en maintenant le clic */
	private static void consumed(Minecraft mc) {
		String now = mc.player.isUsingItem() ? describe(mc, mc.player.getUseItem()) : "";
		if (!now.isEmpty() && using.isEmpty()) write("UTILISE", now);
		using = now;
	}

	private static void scoreboard(Minecraft mc) {
		Scoreboard board = mc.level.getScoreboard();
		Objective objective = null;
		PlayerTeam own = board.getPlayersTeam(mc.player.getScoreboardName());
		if (own != null) {
			// Un scoreboard peut être réservé à la couleur d'équipe du joueur
			for (DisplaySlot slot : DisplaySlot.values()) {
				if (slot.getSerializedName().equals("sidebar.team." + own.getColor().map(Object::toString).orElse(""))) {
					objective = board.getDisplayObjective(slot);
				}
			}
		}
		if (objective == null) objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective == null) return;
		StringBuilder text = new StringBuilder(describe(mc, objective.getDisplayName()));
		List<PlayerScoreEntry> entries = board.listPlayerScores(objective).stream()
			.filter(e -> !e.isHidden())
			.sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
			.toList();
		for (PlayerScoreEntry entry : entries) {
			Component line = PlayerTeam.formatNameForTeam(board.getPlayersTeam(entry.owner()), entry.ownerName());
			text.append("\n  [").append(entry.value()).append("] ").append(describe(mc, line));
		}
		changed("SCOREBOARD", text.toString());
	}

	private static void bossBars(Minecraft mc) {
		StringBuilder text = new StringBuilder();
		((BossOverlayAccessor) mc.gui.hud.getBossOverlay()).lghud$events().values().forEach(bar ->
			text.append("\n  ").append(Math.round(bar.getProgress() * 100)).append(" % ").append(bar.getColor()).append(' ').append(describe(mc, bar.getName())).append(widths(mc, bar.getName())));
		changed("BARRES DE BOSS", text.toString());
	}

	/** Largeur de chaque caractère avec sa police : les barres de Lostgard sont faites d'images et d'espaces négatifs */
	private static String widths(Minecraft mc, Component text) {
		StringBuilder widths = new StringBuilder("\n    largeur totale ").append(mc.font.width(text)).append(" :");
		text.visit((style, part) -> {
			part.codePoints().forEach(c -> {
				String s = Character.toString(c);
				widths.append(' ').append(escape(s)).append('=').append(mc.font.width(Component.literal(s).withStyle(style)));
			});
			return Optional.empty();
		}, Style.EMPTY);
		return widths.toString();
	}

	/** Textes flottants à moins de 8 blocs (temps restant au-dessus d'un inkubatar…) */
	private static void holograms(Minecraft mc) {
		StringBuilder text = new StringBuilder();
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity instanceof Player || entity.distanceToSqr(mc.player) > 64) continue;
			Component shown = entity instanceof Display.TextDisplay display ? display.getText() : entity.getCustomName();
			if (shown == null || shown.getString().isBlank()) continue;
			text.append("\n  ").append(entity.blockPosition().toShortString()).append(" : ").append(describe(mc, shown));
		}
		changed("TEXTES FLOTTANTS", text.toString());
	}

	/** Clic droit sur un bloc avec un objet (œuf posé dans l'inkubatar…) */
	static void clicked(ItemStack stack, BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		if (stack.isEmpty() || !ready(mc)) return;
		changed("CLIC SUR BLOC", mc.level.getBlockState(pos).getBlock().getDescriptionId() + " en " + pos.toShortString() + " avec " + describe(mc, stack));
	}

	private static void effects(Minecraft mc) {
		StringBuilder text = new StringBuilder();
		for (MobEffectInstance effect : mc.player.getActiveEffects()) {
			text.append("\n  ").append(effect.getEffect().getRegisteredName()).append(" niveau ").append(effect.getAmplifier() + 1)
				.append(", ").append(effect.getDuration() / 20).append(" s");
		}
		changed("EFFETS", text.toString());
	}

	private static void inventory(Minecraft mc) {
		Inventory inventory = mc.player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			// Chaque objet une seule fois, sauf celui en main (niveau ou énergie qui montent)
			if (stack.isEmpty() || i == inventory.getSelectedSlot()) continue;
			String text = describe(mc, stack);
			if (seen.putIfAbsent("OBJET" + pattern(text), System.currentTimeMillis()) == null) write("OBJET", text);
		}
		ItemStack held = mc.player.getMainHandItem();
		changed("EN MAIN", held.isEmpty() ? "" : describe(mc, held));
	}

	private static void menu(Minecraft mc) {
		if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
			last.remove("MENU");
			return;
		}
		StringBuilder text = new StringBuilder(describe(mc, screen.getTitle()));
		boolean items = false;
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container instanceof Inventory || !slot.hasItem()) continue;
			items = true;
			text.append("\n  [").append(slot.index).append("] ").append(describe(mc, slot.getItem()));
		}
		if (items) changed("MENU", text.toString());
	}

	private static void text(Minecraft mc, String source, Component text) {
		changed(source, text == null ? "" : describe(mc, text));
	}

	private static void changed(String source, String text) {
		if (text.equals(last.getOrDefault(source, ""))) return;
		long now = System.currentTimeMillis();
		String key = source + pattern(text);
		Long before = seen.get(key);
		if (before != null && now - before < REPEAT_MS) return;
		seen.put(key, now);
		last.put(source, text);
		write(source, text.isEmpty() ? "(vide)" : text);
	}

	private static String pattern(String text) {
		return text.replaceAll("\\d+", "#");
	}

	/** Texte lisible, puis sa version complète (couleurs, polices : les images d'ItemsAdder en dépendent) */
	private static String describe(Minecraft mc, Component text) {
		return text.getString().replace("\n", "\\n") + "   " + json(mc, ComponentSerialization.CODEC, text);
	}

	private static String describe(Minecraft mc, ItemStack stack) {
		return stack.getHoverName().getString() + "   " + json(mc, ItemStack.CODEC, stack);
	}

	private static <T> String json(Minecraft mc, Codec<T> codec, T value) {
		return codec.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), value)
			.mapOrElse((JsonElement json) -> escape(GSON.toJson(json)), error -> "(illisible : " + error.message() + ")");
	}

	/** Les caractères spéciaux (images) en \\uXXXX, pour les reconnaître sans la police du serveur */
	private static String escape(String text) {
		StringBuilder escaped = new StringBuilder(text.length());
		for (char c : text.toCharArray()) {
			if (c < 0x2000) escaped.append(c);
			else escaped.append(String.format("\\u%04x", (int) c));
		}
		return escaped.toString();
	}

	private static void write(String source, String text) {
		if (out == null) return;
		String line = "[" + LocalTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_TIME) + "] " + source + " : " + text + "\n";
		try {
			out.write(line);
			written += line.length();
			if (written > MAX_CHARS) {
				out.write("Fichier trop gros : espion arrêté\n");
				enabled = false;
				stop();
			}
		} catch (IOException e) {
			LgHud.LOGGER.error("Espion : écriture impossible", e);
			enabled = false;
			stop();
		}
	}

	private static void flush() {
		if (out == null) return;
		try {
			out.flush();
		} catch (IOException e) {
			LgHud.LOGGER.error("Espion : écriture impossible", e);
			enabled = false;
			stop();
		}
	}
}
