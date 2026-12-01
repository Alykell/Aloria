package fr.alykell.aloria.hud.mixin;

//#if MC >= 12003
import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.KeptServerPacks;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.client.resources.server.ServerPackManager;
import net.minecraft.network.Connection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * « Garder les packs des serveurs » (voir KeptServerPacks) : packs du dernier serveur chargés au lancement du jeu, et
 * rechargement des ressources évité quand le serveur ne demande que des packs déjà chargés (passage du lobby au jeu
 * derrière un proxy, reconnexion, déconnexion). Le serveur reçoit les mêmes réponses que d'habitude (« chargé »).
 */
@Mixin(DownloadedPackSource.class)
public abstract class ServerPacksMixin implements KeptServerPacks.Preloader {
	@Shadow
	private RepositorySource packSource;

	@Shadow
	private PackReloadConfig.Callbacks pendingReload;

	private static long aloria$size(Path path) {
		try {
			return java.nio.file.Files.size(path);
		} catch (Exception e) {
			return 0;
		}
	}

	@Shadow
	private List<Pack> loadRequestedPacks(List<PackReloadConfig.IdAndPath> packsToLoad) {
		throw new AssertionError();
	}

	@Shadow
	private static RepositorySource configureSource(List<Pack> packs) {
		throw new AssertionError();
	}

	/**
	 * Au lancement du jeu, avant le premier chargement des ressources (appelé par AloriaHud : le mod démarre après la
	 * création de cette classe) : packs retenus à la dernière partie.
	 */
	@Inject(method = "<init>", at = @At("RETURN"))
	private void aloria$preloadIfReady(CallbackInfo ci) {
		aloria$preload(); // si le mod a déjà démarré
	}

	@Override
	public void aloria$preload() {
		if (!KeptServerPacks.active.isEmpty()) return;
		List<KeptServerPacks.Entry> saved = KeptServerPacks.loadSaved();
		if (saved.isEmpty()) return;
		List<PackReloadConfig.IdAndPath> list = new ArrayList<>();
		for (KeptServerPacks.Entry e : saved) list.add(new PackReloadConfig.IdAndPath(e.id(), e.path()));
		List<Pack> packs = loadRequestedPacks(list);
		if (packs == null) return;
		packSource = configureSource(packs);
		KeptServerPacks.active = saved;
		KeptServerPacks.owned = saved;
		AloriaHud.LOGGER.info("[server-packs] {} pack(s) de {} préchargé(s)", saved.size(), KeptServerPacks.address);
	}

	@Inject(method = "startReload", at = @At("HEAD"), cancellable = true)
	private void aloria$skipReload(PackReloadConfig.Callbacks callbacks, CallbackInfo ci) {
		List<PackReloadConfig.IdAndPath> wanted = callbacks.packsToLoad();
		List<Path> paths = new ArrayList<>();
		for (PackReloadConfig.IdAndPath p : wanted) paths.add(p.path());
		boolean on = KeptServerPacks.enabledFor(KeptServerPacks.connectingTo);
		boolean sameServer = KeptServerPacks.connectingTo != null && KeptServerPacks.connectingTo.equals(KeptServerPacks.address);
		if (on && sameServer && !KeptServerPacks.hasForeign() && KeptServerPacks.covers(paths)) {
			// Tout est déjà chargé (ou le serveur retire ses packs) : on les garde, sans recharger
			AloriaHud.LOGGER.info("[server-packs] {} pack(s) demandé(s), déjà chargés : pas de rechargement", wanted.size());
			ci.cancel();
			callbacks.onSuccess();
			return;
		}
		List<KeptServerPacks.Entry> entries = new ArrayList<>();
		for (PackReloadConfig.IdAndPath p : wanted) entries.add(new KeptServerPacks.Entry(p.id(), p.path()));

		// Autre serveur (non coché) ou solo, packs gardés partout : ceux du serveur coché restent dessous, ceux
		// de cet autre serveur (s'il en a) se chargent par-dessus, et repartent quand il les retire
		if (!on && !sameServer && KeptServerPacks.keptEverywhere(KeptServerPacks.address) && !KeptServerPacks.owned.isEmpty()) {
			List<KeptServerPacks.Entry> all = new ArrayList<>(KeptServerPacks.owned);
			for (KeptServerPacks.Entry e : entries) {
				if (all.stream().noneMatch(o -> KeptServerPacks.samePath(o.path(), e.path()))) all.add(e);
			}
			if (KeptServerPacks.samePacks(all, KeptServerPacks.active)) {
				AloriaHud.LOGGER.info("[server-packs] packs de {} gardés ici : pas de rechargement", KeptServerPacks.address);
				ci.cancel();
				callbacks.onSuccess();
				return;
			}
			if (aloria$reloadWith(all, callbacks, ci)) {
				AloriaHud.LOGGER.info("[server-packs] {} pack(s) de ce serveur par-dessus ceux de {}", all.size() - KeptServerPacks.owned.size(), KeptServerPacks.address);
				return;
			}
		}

		if (on && sameServer) {
			// Même serveur : on garde aussi ses autres packs (ex. Lostgard retire le pack du lobby en passant au
			// skyblock, et inversement) pour que les passages suivants ne rechargent plus rien
			List<KeptServerPacks.Entry> all = new ArrayList<>();
			for (KeptServerPacks.Entry e : KeptServerPacks.owned) {
				if (entries.stream().noneMatch(w -> w.id().equals(e.id()))) all.add(e);
			}
			if (!all.isEmpty()) {
				all.addAll(entries);
				// Le plus gros pack (celui du jeu, souvent) au-dessus des autres
				all.sort(java.util.Comparator.comparingLong(e -> aloria$size(e.path())));
				if (aloria$reloadWith(all, callbacks, ci)) {
					AloriaHud.LOGGER.info("[server-packs] {} pack(s) demandé(s), {} gardé(s) ensemble", wanted.size(), all.size());
					KeptServerPacks.owned = all;
					KeptServerPacks.save(KeptServerPacks.connectingTo, all);
					return;
				}
			}
		}
		KeptServerPacks.active = entries;
		KeptServerPacks.owned = entries;
		KeptServerPacks.address = KeptServerPacks.connectingTo;
		if (on && !entries.isEmpty()) {
			KeptServerPacks.save(KeptServerPacks.connectingTo, entries);
		}
	}

	/** Recharge les ressources avec ces packs (dans l'ordre, le dernier au-dessus) ; false si l'un d'eux est illisible */
	private boolean aloria$reloadWith(List<KeptServerPacks.Entry> entries, PackReloadConfig.Callbacks callbacks, CallbackInfo ci) {
		List<PackReloadConfig.IdAndPath> list = new ArrayList<>();
		for (KeptServerPacks.Entry e : entries) list.add(new PackReloadConfig.IdAndPath(e.id(), e.path()));
		List<Pack> packs = loadRequestedPacks(list);
		if (packs == null) return false;
		ci.cancel();
		pendingReload = callbacks; // le jeu appelle onSuccess à la fin du rechargement
		packSource = configureSource(packs);
		KeptServerPacks.active = entries;
		Minecraft.getInstance().reloadResourcePacks();
		return true;
	}

	/**
	 * Autre serveur que celui des packs gardés : on les retire (il n'en enverra peut-être pas), sauf s'ils sont gardés
	 * partout et que ce serveur-là n'est pas lui-même coché (ses packs à lui remplaceraient les autres).
	 */
	@Inject(method = "configureForServerControl", at = @At("HEAD"))
	private void aloria$serverChanged(Connection connection, ServerPackManager.PackPromptStatus status, CallbackInfo ci) {
		// connectingTo : adresse tapée par le joueur, notée au clic sur « Rejoindre » (ConnectTargetMixin)
		String key = KeptServerPacks.connectingTo;
		if (key != null && key.equals(KeptServerPacks.address)) return;
		if (KeptServerPacks.keptEverywhere(KeptServerPacks.address) && !KeptServerPacks.enabledFor(key)) return;
		aloria$dropKept();
	}

	@Inject(method = "configureForLocalWorld", at = @At("HEAD"))
	private void aloria$localWorld(CallbackInfo ci) {
		KeptServerPacks.connectingTo = null;
		if (!KeptServerPacks.keptEverywhere(KeptServerPacks.address)) aloria$dropKept();
	}

	private void aloria$dropKept() {
		if (KeptServerPacks.active.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (KeptServerPacks.active.isEmpty()) return;
			AloriaHud.LOGGER.info("[server-packs] autre serveur : packs de {} retirés", KeptServerPacks.address);
			KeptServerPacks.active = List.of();
			KeptServerPacks.owned = List.of();
			KeptServerPacks.address = null;
			packSource = configureSource(List.of());
			mc.reloadResourcePacks();
		});
	}
}
//#else
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import org.spongepowered.asm.mixin.Pseudo;
//$$
//$$ /** Avant 1.20.3 : un seul pack par serveur, géré autrement (pas de préchargement des packs des serveurs). */
//$$ @Pseudo
//$$ @Mixin(targets = "net.minecraft.client.resources.server.DownloadedPackSource")
//$$ public abstract class ServerPacksMixin {}
//#endif
