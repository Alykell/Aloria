package fr.alykell.lghud;

import fr.alykell.lghud.mixin.HudTitleAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Gros message à l'écran (titre du jeu, comme celui de Lostgard pour un objet près de casser) quand une expédition rentre,
 * qu'un familier est reposé ou que l'œuf est prêt. Chaque message s'active dans /options → LG-HUD.
 */
public final class Alerts {
	private static final int TITLE_COLOR = 0x7DFFBE;
	private static final int DETAIL_COLOR = 0xFFFFFF;
	/** Fini pendant un changement de serveur : annoncé à l'arrivée ; au-delà, c'est trop vieux */
	private static final long LATE_MS = 120_000;
	/** Réveils presque en même temps (le menu ne donne que la minute) : un seul message, au dernier */
	private static final long TOGETHER_MS = 60_000;
	/** Attente au plus qu'un titre du serveur ait fini de s'afficher */
	private static final long WAIT_MS = 10_000;

	private record Message(String title, String detail, long at) {
	}

	private static final Deque<Message> WAITING = new ArrayDeque<>();
	private static long checked;

	private Alerts() {
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !LgHud.onLostgard()) return;
		long now = System.currentTimeMillis();
		if (now - checked > LATE_MS) checked = checked == 0 ? now : now - LATE_MS;
		Options options = Options.get();
		List<Pets.Trip> trips = finished(Pets.trips(), Pets.Trip::end, now, 0);
		if (options.tripAlert) {
			for (Pets.Trip trip : trips) add("Expédition rentrée !", trip.pets().isEmpty() ? "" : trip.pets() + " • " + trip.place(), now);
		}
		List<Pets.Rest> rests = finished(Pets.rests(), Pets.Rest::end, now, TOGETHER_MS);
		if (options.kennelAlert && !rests.isEmpty()) add("Repos terminé !", names(rests, Pets.Rest::name), now);
		if (options.eggAlert && Egg.end() > checked && Egg.end() <= now) add("Prêt à éclore !", Egg.name(), now);
		checked = now;
		show(mc, now);
	}

	/** Ce qui a fini depuis la dernière vérification ; ce qui finit à moins de `together` d'écart attend le dernier */
	private static <T> List<T> finished(List<T> all, ToLongFunction<T> end, long now, long together) {
		long[] over = all.stream().mapToLong(end).filter(at -> at > checked && at <= now)
			.filter(at -> all.stream().mapToLong(end).noneMatch(other -> other > now && other <= at + together)).toArray();
		return all.stream().filter(one -> {
			long at = end.applyAsLong(one);
			return Arrays.stream(over).anyMatch(last -> at <= last && at >= last - together);
		}).toList();
	}

	private static <T> String names(List<T> pets, Function<T, String> name) {
		List<String> names = pets.stream().map(name).toList();
		if (names.contains("")) return names.size() == 1 ? "1 familier" : names.size() + " familiers";
		return String.join(", ", names);
	}

	private static void add(String title, String detail, long now) {
		WAITING.add(new Message(title, detail, now));
	}

	private static void show(Minecraft mc, long now) {
		Message message = WAITING.peek();
		if (message == null) return;
		if (((HudTitleAccessor) mc.gui.hud).lghud$titleTime() > 0 && now - message.at() < WAIT_MS) return;
		WAITING.poll();
		Component title = Component.literal(message.title()).withStyle(s -> s.withColor(TITLE_COLOR));
		Component detail = Component.literal(message.detail()).withStyle(s -> s.withColor(DETAIL_COLOR));
		mc.gui.hud.setTimes(10, 70, 20);
		// Un titre est 4 fois plus grand que le texte : sur un petit écran, il passe en sous-titre (2 fois)
		if (mc.font.width(title) * 4 > mc.getWindow().getGuiScaledWidth() - 10) {
			mc.gui.hud.setSubtitle(title);
			mc.gui.hud.setTitle(Component.empty());
		} else {
			mc.gui.hud.setSubtitle(detail);
			mc.gui.hud.setTitle(title);
		}
		if (Options.get().alertSound) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1f));
	}
}
