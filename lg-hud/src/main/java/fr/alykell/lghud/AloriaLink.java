package fr.alykell.lghud;

import fr.alykell.aloria.hud.module.EffectsModule;
import net.fabricmc.loader.api.FabricLoader;

/** Aloria HUD, s'il est là : les boosters vont dans son module Effets (place et style réglés là-bas). Sans lui, BoosterHud les dessine. */
public final class AloriaLink {
	private static boolean active;

	private AloriaLink() {
	}

	static void connect() {
		if (!FabricLoader.getInstance().isModLoaded("aloriahud")) return;
		try {
			Effects.add();
			active = true;
		} catch (LinkageError e) {
			LgHud.LOGGER.warn("Aloria HUD trop ancien pour afficher les boosters : LG-HUD les affiche lui-même");
		}
	}

	public static boolean active() {
		return active;
	}

	/** À part : cette classe n'est chargée que si Aloria HUD est là */
	private static final class Effects {
		static void add() {
			EffectsModule.addSource(() -> Boosters.active().stream()
				.map(b -> new EffectsModule.ExtraEffect(b.icon(), b.name(), b.detail(), b.seconds())).toList());
		}
	}
}
