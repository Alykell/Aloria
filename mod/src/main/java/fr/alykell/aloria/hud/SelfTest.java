package fr.alykell.aloria.hud;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import fr.alykell.aloria.hud.config.ModuleSettings;
import fr.alykell.aloria.hud.module.HudModule;
import fr.alykell.aloria.hud.screen.AloriaScreen;
import fr.alykell.aloria.hud.screen.HudLayoutScreen;
import fr.alykell.aloria.hud.screen.HudMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.input.MouseButtonEvent;
//#if MC >= 12109
import net.minecraft.client.input.MouseButtonInfo;
//#endif
import net.fabricmc.fabric.api.client.screen.v1.Screens;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/**
 * Auto-test de l'interface, activé uniquement avec -Daloriahud.selftest=<dossier>.
 * Passe par le vrai gestionnaire de souris du jeu (mouvements et clics simulés),
 * vérifie chaque étape, prend des captures puis ferme le jeu.
 */
public final class SelfTest {
	private record Step(String name, int delay, BooleanSupplier action) {
	}

	private static final ArrayDeque<Step> STEPS = new ArrayDeque<>();
	private static Path output;
	private static int wait;
	private static int inWorldTicks;
	private static int failures;
	private static int retries;
	private static String lastMissing = "";
	/** Nombre de ticks d'attente maximum pour qu'une zone apparaisse (2 s) */
	private static final int MAX_RETRIES = 40;
	/** Suivi du creeper qui hésite : ticks écoulés, et ticks où l'étiquette serait cachée */
	private static int hesitantTicks;
	private static int hiddenOld;
	private static int hiddenNew;

	private SelfTest() {
	}

	public static boolean enabled() {
		return System.getProperty("aloriahud.selftest") != null;
	}

	private static void log(String message) {
		AloriaHud.LOGGER.info("[selftest] {}", message);
	}

	private static ModuleSettings settings(String id) {
		for (HudModule m : AloriaHud.modules()) if (m.id().equals(id)) return AloriaHud.config().get(m);
		throw new IllegalArgumentException(id);
	}

	// ---------------------------------------------------------------- souris simulée

	private static void moveTo(Minecraft mc, double guiX, double guiY) {
		// Coordonnées « écran » de la fenêtre (mise à l'échelle Windows comprise), comme une vraie souris
		Window w = mc.getWindow();
		double sx = guiX * w.getScreenWidth() / w.getGuiScaledWidth();
		double sy = guiY * w.getScreenHeight() / w.getGuiScaledHeight();
		//#if MC >= 260000
		// Signature différente selon la version (26.2 : 3 paramètres, 26.3 : 5) : appel par réflexion
		Method move = mouseMethod("onMove");
		if (move.getParameterCount() == 3) call(move, mc, w.handle(), sx, sy);
		else call(move, mc, w.handle(), sx, sy, 0.0, 0.0);
		//#else
		//$$ // Jeu obfusqué : pas de réflexion par nom, invoker remappé
		//$$ ((fr.alykell.aloria.hud.mixin.InputInvoker) mc.mouseHandler).invokeOnMove(w.handle(), sx, sy);
		//#endif
	}

	private static void button(Minecraft mc, boolean press) {
		//#if MC >= 260000
		// Privée en 26.2 : appel par réflexion
		call(mouseMethod("onButton"), mc, mc.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), press ? 1 : 0);
		//#elseif MC >= 12109
		//$$ ((fr.alykell.aloria.hud.mixin.InputInvoker) mc.mouseHandler)
		//$$ 	.invokeOnButton(mc.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), press ? 1 : 0);
		//#else
		//$$ ((fr.alykell.aloria.hud.mixin.InputInvoker) mc.mouseHandler)
		//$$ 	.invokeOnPress(mc.getWindow().handle(), InputConstants.MOUSE_BUTTON_LEFT, press ? 1 : 0, 0);
		//#endif
	}

	private static Method mouseMethod(String name) {
		for (Method m : MouseHandler.class.getDeclaredMethods()) {
			if (m.getName().equals(name) && m.getParameterTypes().length > 0 && m.getParameterTypes()[0] == long.class) {
				m.setAccessible(true);
				return m;
			}
		}
		throw new IllegalStateException("MouseHandler." + name + " introuvable");
	}

	private static void call(Method method, Minecraft mc, Object... args) {
		try {
			method.invoke(mc.mouseHandler, args);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	/** Écran et image du dernier clic : les zones cliquables doivent être redessinées avant le suivant */
	private static Object clickedScreen;
	private static int clickedFrame;

	private static boolean clickAt(Minecraft mc, double x, double y) {
		if (mc.gui.screen() instanceof AloriaScreen screen) {
			clickedScreen = screen;
			clickedFrame = screen.frame();
		}
		moveTo(mc, x, y);
		Window w = mc.getWindow();
		var before = mc.gui.screen();
		log(String.format("clic visé (%.1f, %.1f) → souris du jeu (%.1f, %.1f), écran %s",
			//#if MC >= 12106
			x, y, mc.mouseHandler.getScaledXPos(w), mc.mouseHandler.getScaledYPos(w), before == null ? "aucun" : before.getClass().getSimpleName()));
			//#else
			//$$ x, y, mc.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth(), mc.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight(),
			//$$ before == null ? "aucun" : before.getClass().getSimpleName()));
			//#endif
		button(mc, true);
		button(mc, false);
		var after = mc.gui.screen();
		if (after != before) log("→ l'écran devient " + (after == null ? "aucun" : after.getClass().getSimpleName()));
		return true;
	}

	/**
	 * Clique au centre d'une zone de l'écran Aloria ouvert.
	 * Renvoie faux tant que la zone n'est pas encore dessinée : l'étape sera réessayée.
	 */
	private static boolean click(Minecraft mc, String id) {
		lastMissing = id;
		if (!(mc.gui.screen() instanceof AloriaScreen screen)) return false;
		// Jeu lent : les zones datent peut-être d'avant le clic précédent (ex. sélecteur encore ouvert)
		if (screen == clickedScreen && screen.frame() <= clickedFrame + 1) return false;
		int[] c = screen.hitCenter(id);
		if (c == null) return false;
		return clickAt(mc, c[0], c[1]);
	}

	/** Tape du texte comme au clavier (signature différente selon la version : appel par réflexion) */
	private static void type(Minecraft mc, String text) {
		//#if MC < 260000
		//$$ var keyboard = (fr.alykell.aloria.hud.mixin.KeyboardInvoker) mc.keyboardHandler;
		//$$ for (int cp : text.codePoints().toArray()) {
		//#if MC >= 12109
		//$$ 	keyboard.invokeCharTyped(mc.getWindow().handle(), new net.minecraft.client.input.CharacterEvent(cp, 0));
		//#else
		//$$ 	keyboard.invokeCharTyped(mc.getWindow().handle(), cp, 0);
		//#endif
		//$$ }
		//$$ if (true) return;
		//#endif
		for (Method m : KeyboardHandler.class.getDeclaredMethods()) {
			if (!m.getName().equals("charTyped") || m.getParameterTypes().length == 0 || m.getParameterTypes()[0] != long.class) continue;
			m.setAccessible(true);
			for (int cp : text.codePoints().toArray()) {
				try {
					Class<?> second = m.getParameterTypes()[1];
					if (m.getParameterCount() == 2 && second != int.class) {
						m.invoke(mc.keyboardHandler, mc.getWindow().handle(), second.getConstructor(int.class).newInstance(cp));
					} else if (m.getParameterCount() == 3) {
						m.invoke(mc.keyboardHandler, mc.getWindow().handle(), cp, 0);
					} else {
						m.invoke(mc.keyboardHandler, mc.getWindow().handle(), cp);
					}
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			}
			return;
		}
		throw new IllegalStateException("KeyboardHandler.charTyped introuvable");
	}

	private static boolean check(String what, boolean ok) {
		log((ok ? "OK : " : "ÉCHEC : ") + what);
		if (!ok) failures++;
		return true;
	}

	private static boolean screenshot(Minecraft mc, String name) {
		//#if MC >= 12106
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), (NativeImage image) -> {
		//#else
		//$$ // Avant 1.21.6 : capture immédiate
		//$$ java.util.function.Consumer<NativeImage> save = (NativeImage image) -> {
		//#endif
			try (image) {
				image.writeToFile(output.resolve(name + ".png"));
				log("capture " + name);
			} catch (Exception e) {
				AloriaHud.LOGGER.error("capture impossible", e);
			}
		//#if MC >= 12106
		});
		//#else
		//$$ };
		//$$ save.accept(Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget()));
		//#endif
		return true;
	}

	// ---------------------------------------------------------------- scénario

	public static void init() {
		output = Path.of(System.getProperty("aloriahud.selftest"));
		try {
			Files.createDirectories(output);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}

		Minecraft mc = Minecraft.getInstance();
		if (menuOnly()) {
			addMenuSteps(mc);
			return;
		}
		if (System.getProperty("aloriahud.selftest.mockup") != null) {
			addMockupSteps(mc);
			return;
		}
		if (System.getProperty("aloriahud.selftest.perf") != null) {
			addPerfSteps(mc);
			return;
		}
		if (System.getProperty("aloriahud.selftest.cosmetics") != null) {
			addCosmeticsSteps(mc);
			return;
		}
		add("premier lancement : seul FPS actif", 0, () -> {
			mc.gui.setScreen(null);
			boolean onlyFps = AloriaHud.modules().stream().allMatch(m -> AloriaHud.config().get(m).enabled == m.id().equals("fps"));
			return check("seul le module FPS est actif par défaut", onlyFps);
		});
		add("capture du HUD", 20, () -> screenshot(mc, "01-hud-defaut"));
		add("ouvrir le menu Échap", 5, () -> {
			mc.gui.setScreen(new PauseScreen(true));
			return true;
		});
		add("bouton Aloria HUD dans le menu Échap", 10, () -> {
			AbstractWidget hudButton = Screens.getWidgets(mc.gui.screen()).stream()
				.filter(w -> w.getMessage().getString().contains("Aloria HUD")).findFirst().orElse(null);
			check("le bouton « Aloria HUD » est présent", hudButton != null);
			screenshot(mc, "02-menu-echap");
			if (hudButton == null) return true;
			return clickAt(mc, hudButton.getX() + hudButton.getWidth() / 2.0, hudButton.getY() + hudButton.getHeight() / 2.0);
		});
		add("menu des modules ouvert", 10, () -> {
			check("le clic ouvre le menu des modules", mc.gui.screen() instanceof HudMenuScreen);
			return screenshot(mc, "03-menu-modules");
		});
		add("onglet PvP", 2, () -> click(mc, "tab:pvp"));
		add("activer CPS depuis sa carte", 5, () -> click(mc, "toggle:cps"));
		add("CPS activé", 3, () -> check("le bouton Activé de la carte CPS fonctionne", settings("cps").enabled));
		add("capture onglet PvP", 5, () -> screenshot(mc, "04-onglet-pvp"));
		add("onglet Tous", 2, () -> click(mc, "tab:all"));
		add("ouvrir les réglages de FPS", 3, () -> click(mc, "gear:fps"));
		add("ouvrir le sélecteur (texte)", 3, () -> click(mc, "pick:text"));
		add("capture du sélecteur", 5, () -> screenshot(mc, "05a-selecteur-couleur"));
		add("couleur sable", 2, () -> click(mc, "preset:2"));
		add("couleur appliquée", 2, () -> check("le sélecteur change la couleur du texte", settings("fps").color == Theme.PALETTE[2]));
		add("teinte à la barre", 2, () -> click(mc, "picker:hue"));
		add("teinte appliquée", 2, () -> check("la barre de teinte change la couleur", settings("fps").color != Theme.PALETTE[2]));
		add("valider la couleur", 2, () -> click(mc, "btn:OK"));
		add("ouvrir le sélecteur (fond)", 3, () -> click(mc, "pick:bg"));
		add("fond vert", 2, () -> click(mc, "preset:4"));
		add("fond appliqué (couleur)", 2, () -> check("le sélecteur change la couleur du fond", settings("fps").bgColor == (Theme.PALETTE[4] & 0xFFFFFF)));
		add("taper un code couleur", 2, () -> {
			if (!(mc.gui.screen() instanceof HudMenuScreen menu) || menu.hexBoxForTest() == null) return check("champ du code couleur présent", false);
			menu.hexBoxForTest().setValue("");
			type(mc, "ff6b00");
			return true;
		});
		add("code appliqué", 2, () -> check("le code tapé change la couleur (" + Integer.toHexString(settings("fps").bgColor) + ")", settings("fps").bgColor == 0xFF6B00));
		add("capture du sélecteur (code)", 3, () -> screenshot(mc, "05e-code-couleur"));
		add("clic hors du sélecteur", 2, () -> clickAt(mc, 2, 2));
		add("rouvrir le sélecteur (texte)", 3, () -> click(mc, "pick:text"));
		add("couleur récente", 3, () -> click(mc, "recent:0"));
		add("récente appliquée", 2, () -> check("la couleur récente s'applique (" + Integer.toHexString(settings("fps").color) + ")", (settings("fps").color & 0xFFFFFF) == 0xFF6B00));
		add("fermer (récentes)", 2, () -> click(mc, "btn:OK"));
		add("sélecteur fermé", 2, () -> click(mc, "font:next"));
		add("police suivante", 2, () -> check("le sélecteur de police change la police (" + settings("fps").font + ")", settings("fps").font.equals("inter")));
		add("défiler les réglages", 2, () -> {
			if (mc.gui.screen() instanceof HudMenuScreen menu) menu.mouseScrolled(0, 0, 0, -10);
			return true;
		});
		add("bordure plus épaisse", 2, () -> click(mc, "border:+"));
		add("bordure appliquée", 2, () -> check("le bouton + épaissit la bordure", settings("fps").borderWidth == 2));
		add("appliquer à tous", 2, () -> click(mc, "apply-all"));
		add("style appliqué à tous", 2, () -> check("« Appliquer à tous » copie fond et bordure sur tous les modules",
			AloriaHud.modules().stream().allMatch(m -> AloriaHud.config().get(m).borderWidth == 2 && AloriaHud.config().get(m).bgColor == 0xFF6B00)));
		add("cacher avec le chat", 2, () -> click(mc, "hideInChat"));
		add("option chat appliquée", 2, () -> check("l'interrupteur « Cacher quand le chat est ouvert » fonctionne", settings("fps").hideInChat));
		add("style indépendant", 2, () -> click(mc, "ownStyle"));
		add("option style appliquée", 2, () -> check("l'interrupteur « Ignorer tous les modules » fonctionne", settings("fps").ownStyle));
		add("capture bordure", 3, () -> screenshot(mc, "05d-bordure"));
		add("remonter les réglages", 2, () -> {
			if (mc.gui.screen() instanceof HudMenuScreen menu) menu.mouseScrolled(0, 0, 0, 10);
			return true;
		});
		add("fond désactivé", 2, () -> click(mc, "background"));
		add("fond appliqué", 2, () -> check("l'interrupteur Fond fonctionne", !settings("fps").background));
		add("capture des réglages", 3, () -> screenshot(mc, "05b-reglages"));
		add("fond réactivé", 2, () -> click(mc, "background"));
		add("taille au curseur", 2, () -> {
			if (!(mc.gui.screen() instanceof AloriaScreen screen) || screen.hitCenter("slider") == null) {
				lastMissing = "slider";
				return false;
			}
			int[] c = screen.hitCenter("slider");
			return clickAt(mc, c[0] + 30, c[1]);
		});
		add("taille appliquée", 3, () -> {
			check("le curseur change la taille", settings("fps").scale > 1.0f);
			return screenshot(mc, "05-reglages-fps");
		});
		add("opacité au curseur", 2, () -> {
			if (!(mc.gui.screen() instanceof AloriaScreen screen) || screen.hitCenter("opacity") == null) {
				lastMissing = "opacity";
				return false;
			}
			int[] c = screen.hitCenter("opacity");
			return clickAt(mc, c[0], c[1]);
		});
		add("opacité appliquée", 2, () -> check("le curseur d'opacité fonctionne (" + settings("fps").opacity + "%)", Math.abs(settings("fps").opacity - 50) <= 5));
		add("retour à la grille", 2, () -> click(mc, "btn:" + Tr.tr("menu.back")));
		add("onglet Général", 2, () -> click(mc, "tab:general"));
		// Police du jeu par défaut ; la suivante est Nunito
		add("police des menus", 3, () -> click(mc, "menufont:next"));
		add("capture onglet Général", 5, () -> {
			check("la police des menus change (" + AloriaHud.config().global().menuFont + ")", AloriaHud.config().global().menuFont.equals("nunito"));
			return screenshot(mc, "05c-general");
		});
		add("couleur commune", 2, () -> click(mc, "sameTextColor"));
		add("couleur commune activée", 2, () -> check("l'interrupteur « Même couleur de texte » fonctionne", AloriaHud.config().global().sameTextColor));
		add("police à tous", 2, () -> {
			// FPS a un style indépendant : sa police ne doit pas changer
			settings("fps").font = "poppins";
			return click(mc, "btn:" + Tr.tr("general.applyFont"));
		});
		add("police à tous appliquée", 2, () -> check("« Appliquer la police à tous » ignore les modules au style indépendant",
			settings("cps").font.equals("nunito") && settings("fps").font.equals("poppins")));
		add("police des menus (retour)", 2, () -> click(mc, "menufont:prev"));
		add("onglet Tous (fin)", 2, () -> click(mc, "tab:all"));
		add("ouvrir la disposition", 3, () -> click(mc, "btn:" + Tr.tr("menu.layout")));
		add("écran de disposition", 5, () -> {
			check("le bouton Disposition ouvre l'éditeur", mc.gui.screen() instanceof HudLayoutScreen);
			return screenshot(mc, "06-disposition");
		});
		add("glisser FPS", 2, () -> {
			HudModule fps = AloriaHud.modules().get(0);
			var b = HudRenderer.bounds(mc, fps, settings("fps"), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), true);
			moveTo(mc, b.x() + 3, b.y() + 3);
			button(mc, true);
			return true;
		});
		add("glisser FPS (déplacement)", 2, () -> {
			moveTo(mc, 120, 90);
			// Minecraft ignore les mouvements quand sa fenêtre n'a pas le focus : on livre le glisser directement
			if (mc.gui.screen() instanceof HudLayoutScreen layout) {
				//#if MC >= 12109
				layout.mouseDragged(new MouseButtonEvent(120, 90, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), 0, 0);
				//#else
				//$$ layout.mouseDragged(120, 90, InputConstants.MOUSE_BUTTON_LEFT, 0, 0);
				//#endif
			}
			return true;
		});
		add("glisser FPS (relâcher)", 2, () -> {
			button(mc, false);
			return true;
		});
		add("FPS déplacé", 2, () -> {
			ModuleSettings s = settings("fps");
			check("le glisser-déposer déplace le module (x=" + s.x + ", y=" + s.y + ")", s.x < 0.5f && s.y > 0.05f);
			return screenshot(mc, "07-apres-glisser");
		});
		add("ancrage automatique", 2, () -> {
			ModuleSettings s = settings("fps");
			int sw = mc.getWindow().getGuiScaledWidth();
			int sh = mc.getWindow().getGuiScaledHeight();
			var b = HudRenderer.bounds(mc, AloriaHud.modules().get(0), s, sw, sh, true);
			String expected = ModuleSettings.autoFor(b.x() + b.width() / 2f, b.y() + b.height() / 2f, sw, sh);
			return check("l'ancrage automatique suit la place à l'écran (" + s.anchor + " / " + s.autoAnchor + ", attendu " + expected + ")",
				ModuleSettings.AUTO.equals(s.anchor) && expected.equals(s.effectiveAnchor()));
		});
		add("choisir un point d'ancrage", 3, () -> {
			anchorBefore = HudRenderer.bounds(mc, AloriaHud.modules().get(0), settings("fps"), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), true);
			return click(mc, "anchor:br");
		});
		add("point d'ancrage choisi", 3, () -> {
			ModuleSettings s = settings("fps");
			var b = HudRenderer.bounds(mc, AloriaHud.modules().get(0), s, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), true);
			check("le point en bas à droite est choisi (" + s.anchor + ")", "br".equals(s.anchor));
			// Le nombre de FPS peut changer de largeur entre les deux mesures : seul ce changement de taille peut décaler le module
			check("changer de point ne déplace pas le module", anchorBefore != null
				&& Math.abs(b.x() - anchorBefore.x()) <= Math.abs(b.width() - anchorBefore.width())
				&& Math.abs(b.y() - anchorBefore.y()) <= Math.abs(b.height() - anchorBefore.height()));
			return screenshot(mc, "07b-point-ancrage");
		});
		add("ancrage remis en automatique", 3, () -> click(mc, "anchor:auto"));
		add("ancrage automatique (retour)", 2, () -> check("« Automatique » remet l'ancrage auto", ModuleSettings.AUTO.equals(settings("fps").anchor)));
		add("terminer la disposition", 2, () -> click(mc, "btn:" + Tr.tr("layout.done")));
		add("retour au menu", 3, () -> check("Terminé ramène au menu des modules", mc.gui.screen() instanceof HudMenuScreen));
		add("fermer", 2, () -> click(mc, "btn:✕"));
		add("HUD final", 10, () -> {
			check("✕ ferme le menu", !(mc.gui.screen() instanceof AloriaScreen));
			mc.gui.setScreen(null);
			return true;
		});
		add("capture finale", 15, () -> screenshot(mc, "08-hud-final"));
		add("HUD complet (style)", 2, () -> {
			for (HudModule m : AloriaHud.modules()) {
				AloriaHud.config().reset(m);
				AloriaHud.config().get(m).enabled = !m.id().equals("speed") && !m.id().equals("clock");
			}
			// Monde de test uniquement : un peu d'armure et des effets pour voir les vrais modules
			var server = mc.getSingleplayerServer();
			if (server != null && mc.player != null) {
				var uuid = mc.player.getUUID();
				server.execute(() -> {
					var player = server.getPlayerList().getPlayer(uuid);
					if (player == null) return;
					player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
					player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
					player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 20 * 90, 1));
					player.addEffect(new MobEffectInstance(MobEffects.SPEED, 20 * 45));
					player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 300));
				});
			}
			return true;
		});
		add("capture HUD complet", 15, () -> screenshot(mc, "09-hud-complet"));
		add("TNT, creeper et bloc visé", 2, () -> {
			// Couleur commune rose, sauf FPS (style indépendant) qui garde la sienne
			AloriaHud.config().global().sameTextColor = true;
			AloriaHud.config().global().textColor = 0xFFFF9EC7;
			settings("fps").ownStyle = true;
			settings("fps").color = 0xFFFFD166;
			settings("fps").hideInChat = true;
			mc.player.setXRot(35f);
			var server = mc.getSingleplayerServer();
			if (server == null) return check("monde solo disponible", false);
			// Restes d'un test interrompu (TNT enregistrée avec le monde) : ils exploseraient sur le joueur
			removeExplosives(mc, true);
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player == null) return;
				var level = player.level();
				var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
				var tntPos = player.position().add(look.scale(6));
				var tnt = new net.minecraft.world.entity.item.PrimedTnt(level, tntPos.x, tntPos.y + 1, tntPos.z, null);
				tnt.setFuse(400);
				tnt.setNoGravity(true);
				level.addFreshEntity(tnt);
				var creeper = net.minecraft.world.entity.EntityTypes.CREEPER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				if (creeper != null) {
					var side = look.yRot((float) Math.toRadians(30)).scale(7);
					creeper.setPos(player.position().add(side).add(0, 1, 0));
					creeper.setNoAi(true);
					creeper.setSwellDir(1);
					level.addFreshEntity(creeper);
				}
			});
			return true;
		});
		add("chronos visibles", 12, () -> {
			int fuses = 0;
			for (var e : mc.level.entitiesForRendering()) {
				if (e instanceof net.minecraft.world.entity.item.PrimedTnt t && t.getFuse() > 0) fuses++;
				if (e instanceof net.minecraft.world.entity.monster.Creeper c && c.getSwellDir() > 0) fuses++;
			}
			check("TNT et creeper amorcés côté client (" + fuses + ")", fuses == 2);
			screenshot(mc, "10-explosions-bloc-vise");
			// Puis regard vers le sol tout proche : un bloc à portée pour le module Bloc visé, quel que soit le relief
			mc.player.setXRot(80f);
			return true;
		});
		add("bloc visé", 3, () -> {
			HudModule look = AloriaHud.modules().stream().filter(m -> m.id().equals("look")).findFirst().orElseThrow();
			check("le module Bloc visé a quelque chose à montrer", look.hasContent(mc));
			mc.player.setXRot(35f);
			return true;
		});
		add("désamorcer le creeper", 1, () -> removeExplosives(mc, false));
		add("creeper qui hésite", 2, () -> {
			// Le serveur bascule le sens du gonflement (2 ticks oui, 1 tick non), comme une cible
			// à la limite de portée : l'étiquette doit rester affichée sans clignoter
			var server = mc.getSingleplayerServer();
			if (server == null) return check("monde solo disponible", false);
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player == null) return;
				var level = player.level();
				var creeper = net.minecraft.world.entity.EntityTypes.CREEPER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				if (creeper == null) return;
				var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
				creeper.setPos(player.position().add(look.scale(5)).add(0, 1, 0));
				creeper.setNoAi(true);
				creeper.setNoGravity(true);
				creeper.setSwellDir(1);
				level.addFreshEntity(creeper);
			});
			hesitantTicks = 0;
			hiddenOld = 0;
			hiddenNew = 0;
			return true;
		});
		add("creeper qui hésite (suivi)", 2, () -> {
			var server = mc.getSingleplayerServer();
			int tick = hesitantTicks++;
			server.execute(() -> server.getAllLevels().forEach(level ->
				level.getEntities(net.minecraft.world.entity.EntityTypes.CREEPER, c -> true).forEach(c -> c.setSwellDir(tick % 3 == 2 ? -1 : 1))));
			for (var e : mc.level.entitiesForRendering()) {
				// Seulement le creeper du test (sans IA) : le monde peut avoir ses propres creepers, cachés à raison
				if (!(e instanceof net.minecraft.world.entity.monster.Creeper c) || !c.isNoAi() || tick < 3) continue;
				if (c.getSwellDir() <= 0) hiddenOld++;
				if (fr.alykell.aloria.hud.module.ExplosionModule.secondsLeft(c, 0) < 0) hiddenNew++;
			}
			if (tick == 13) screenshot(mc, "12-creeper-hesite");
			// Réessayé à chaque tick jusqu'à la fin du suivi
			if (tick < 24) {
				lastMissing = "suivi du creeper";
				return false;
			}
			check("l'ancienne règle aurait fait clignoter l'étiquette (" + hiddenOld + " ticks cachée)", hiddenOld > 0);
			return check("l'étiquette du creeper reste affichée quand il hésite (" + hiddenNew + " ticks cachée)", hiddenNew == 0);
		});
		add("retirer le creeper", 1, () -> removeExplosives(mc, false));
		// Bloc visé sur des animaux : modèle 3D, reproduction (vache qui vient de se reproduire), croissance (veau) ; heure du jeu
		add("vache et veau devant", 2, () -> {
			settings("look").breedInfo = true;
			settings("look").growthInfo = true;
			settings("gameclock").enabled = true;
			spawnAnimal(mc, 1200);
			return true;
		});
		add("viser la vache", 6, () -> aimAtAnimal(mc, false));
		add("capture vache", 3, () -> screenshot(mc, "13-vache-reproduction"));
		add("veau devant", 1, () -> {
			fr.alykell.aloria.hud.module.LookModule.testTarget = null;
			removeAnimals(mc);
			spawnAnimal(mc, -6000);
			return true;
		});
		add("viser le veau", 6, () -> aimAtAnimal(mc, true));
		add("capture veau", 3, () -> {
			screenshot(mc, "14-veau-croissance");
			fr.alykell.aloria.hud.module.LookModule.testTarget = null;
			removeAnimals(mc);
			mc.player.setXRot(35f);
			return true;
		});
		add("cible du Reach", 2, () -> {
			// Zombie immobile à 3 blocs devant le joueur (centre), au même niveau
			var server = mc.getSingleplayerServer();
			if (server == null) return check("monde solo disponible", false);
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player == null) return;
				var level = player.level();
				var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				if (zombie == null) return;
				var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
				zombie.setPos(player.position().add(look.scale(3)));
				zombie.setNoAi(true);
				zombie.setNoGravity(true);
				zombie.setSilent(true);
				level.addFreshEntity(zombie);
			});
			return true;
		});
		add("coup et Reach", 6, () -> {
			net.minecraft.world.entity.Entity target = null;
			for (var e : mc.level.entitiesForRendering()) {
				if (e instanceof net.minecraft.world.entity.Mob m && m.getType() == net.minecraft.world.entity.EntityTypes.ZOMBIE && m.isNoAi()) target = m;
			}
			if (target == null) {
				lastMissing = "zombie du Reach";
				return false;
			}
			mc.gameMode.attack(mc.player, target);
			double reach = Stats.reach();
			// Boîte du zombie : 0,6 de large, donc son bord est à environ 2,7 blocs des yeux
			check(String.format(java.util.Locale.ROOT, "le Reach mesure le coup (%.2f blocs)", reach), reach > 2.5 && reach < 2.95);
			var server = mc.getSingleplayerServer();
			server.execute(() -> server.getAllLevels().forEach(level ->
				level.getEntities(net.minecraft.world.entity.EntityTypes.ZOMBIE, z -> z.isNoAi()).forEach(z -> z.discard())));
			return true;
		});
		add("ouvrir le chat", 2, () -> {
			//#if MC >= 12109
			mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
			//#else
			//$$ mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
			//#endif
			return true;
		});
		add("capture chat ouvert", 10, () -> screenshot(mc, "11-chat-ouvert"));
		addVisualSteps(mc);
		// « Jouer avec des amis » (e4mc, ajouté par le launcher) : le monde ouvert en LAN reçoit une adresse publique
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("e4mc")) {
			add("ouvrir au réseau local (e4mc)", 2, () -> {
				command(mc, "publish");
				return true;
			});
			add("capture adresse e4mc", 200, () -> {
				check("le monde est ouvert au réseau local", mc.getSingleplayerServer().isPublished());
				//#if MC >= 12109
				mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
				//#else
				//$$ mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
				//#endif
				return true;
			});
			add("capture e4mc", 10, () -> screenshot(mc, "20-e4mc"));
		}
		add("retirer la TNT", 20, () -> removeExplosives(mc, true));
		add("fin", 5, () -> {
			log(failures == 0 ? "TERMINÉ : tout est OK" : "TERMINÉ : " + failures + " échec(s)");
			mc.stop();
			return true;
		});
	}

	/** Lance une commande avec les droits du serveur (même syntaxe en 26.2 et 26.3) */
	/** Vache immobile à 3 blocs devant le joueur, d'âge donné (négatif = veau, positif = attente avant reproduction) */
	private static void spawnAnimal(Minecraft mc, int age) {
		var server = mc.getSingleplayerServer();
		if (server == null) return;
		var uuid = mc.player.getUUID();
		server.execute(() -> {
			var player = server.getPlayerList().getPlayer(uuid);
			if (player == null) return;
			var level = player.level();
			var cow = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
			if (cow == null) return;
			var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
			var pos = player.position().add(look.scale(2.5));
			// Posée sur le sol (le terrain peut monter devant le joueur)
			int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(pos.x), (int) Math.floor(pos.z));
			cow.setPos(pos.x, ground, pos.z);
			cow.setYRot(player.getYRot() + 150);
			cow.setNoAi(true);
			cow.setSilent(true);
			cow.setAge(age);
			level.addFreshEntity(cow);
		});
	}

	/** Donne la vache du test au module Bloc visé ; faux tant qu'elle n'est pas arrivée côté client */
	private static boolean aimAtAnimal(Minecraft mc, boolean baby) {
		lastMissing = "vache du test";
		for (var e : mc.level.entitiesForRendering()) {
			if (e instanceof net.minecraft.world.entity.animal.Animal a && a.isNoAi() && a.isBaby() == baby) {
				fr.alykell.aloria.hud.module.LookModule.testTarget = e;
				return true;
			}
		}
		return false;
	}

	private static void removeAnimals(Minecraft mc) {
		var server = mc.getSingleplayerServer();
		if (server == null) return;
		server.execute(() -> server.getAllLevels().forEach(level ->
			level.getEntities(net.minecraft.world.entity.EntityTypes.COW, c -> c.isNoAi()).forEach(c -> c.discard())));
	}

	private static void command(Minecraft mc, String command) {
		var server = mc.getSingleplayerServer();
		if (server != null) server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
	}

	private static fr.alykell.aloria.hud.config.VisualSettings visual() {
		return AloriaHud.config().visual();
	}

	/** Blocs remplacés par de l'eau pour le test du brouillard, remis en place ensuite */
	private static final java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> REPLACED = new java.util.HashMap<>();

	/** Ouvre directement les réglages d'un module de rendu (panneau compact) */
	private static boolean openVisual(Minecraft mc, String section) {
		mc.gui.setScreen(new fr.alykell.aloria.hud.screen.VisualScreen(new HudMenuScreen(null).category("render"), section));
		return true;
	}

	/** Ouvre le menu sur une catégorie, clique une zone puis referme le menu (pour voir le jeu sur la capture) */
	private static void addMenuClick(Minecraft mc, String name, String category, String id) {
		add(name + " (menu)", 2, () -> {
			mc.gui.setScreen(new HudMenuScreen(null).category(category));
			return true;
		});
		add(name, 3, () -> click(mc, id));
		add(name + " (fermer)", 2, () -> {
			mc.gui.setScreen(null);
			return true;
		});
	}

	private static boolean packsCaptured;
	private static HudRenderer.Bounds anchorBefore;

	/** Coche ou décoche un pack dans la page des packs, applique, puis referme le menu */
	private static void addPackSteps(Minecraft mc, String name, String pack) {
		add(name + " (menu)", 2, () -> {
			mc.gui.setScreen(new HudMenuScreen(null).category("packs"));
			return true;
		});
		add(name + " (case)", 3, () -> {
			if (click(mc, "pack:" + pack)) return true;
			// Pack plus bas dans la liste : on la fait défiler jusqu'à lui
			if (mc.gui.screen() instanceof HudMenuScreen menu) menu.mouseScrolled(0, 0, 0, -1);
			return false;
		});
		if (!packsCaptured) {
			packsCaptured = true;
			add("capture page des packs", 3, () -> screenshot(mc, "17d2-page-packs"));
		}
		add(name, 3, () -> click(mc, "packs:apply"));
		add(name + " (fermer)", 2, () -> {
			mc.gui.setScreen(null);
			return true;
		});
	}

	private static void addVisualSteps(Minecraft mc) {
		add("ouvrir le menu (visuel)", 2, () -> {
			mc.gui.setScreen(new HudMenuScreen(null));
			return true;
		});
		add("catégorie Rendu", 2, () -> click(mc, "tab:render"));
		add("capture catégorie Rendu", 3, () -> screenshot(mc, "12b-categorie-rendu"));
		add("carte Mains", 3, () -> click(mc, "gear:hands"));
		add("écran Visuel", 3, () -> {
			check("la carte Mains ouvre ses réglages", mc.gui.screen() instanceof fr.alykell.aloria.hud.screen.VisualScreen);
			// Épée en main, bouclier dans l'autre : on voit les deux réglages
			command(mc, "item replace entity @a weapon.mainhand with minecraft:diamond_sword");
			command(mc, "item replace entity @a weapon.offhand with minecraft:shield");
			mc.player.setXRot(0f);
			return true;
		});
		add("capture mains normales", 10, () -> screenshot(mc, "13-mains-normales"));
		add("taille de la main au curseur", 2, () -> {
			if (!(mc.gui.screen() instanceof AloriaScreen screen) || screen.hitCenter("main:scale") == null) {
				lastMissing = "main:scale";
				return false;
			}
			int[] c = screen.hitCenter("main:scale");
			return clickAt(mc, c[0] - 25, c[1]);
		});
		add("main réduite", 2, () -> check("le curseur Taille réduit la main principale (" + visual().mainHand.scale + ")", visual().mainHand.scale < 1f));
		add("réglages du bouclier", 2, () -> openVisual(mc, "shield"));
		add("bouclier écarté", 2, () -> {
			visual().shield.side = 0.1f;
			visual().shield.height = -0.04f;
			visual().shield.scale = 0.6f;
			return check("le bouclier a ses propres réglages", Visual.transformFor(net.minecraft.world.InteractionHand.OFF_HAND,
				new ItemStack(Items.SHIELD)) == visual().shield);
		});
		add("capture mains réglées", 10, () -> screenshot(mc, "14-mains-reglees"));
		add("réglages du totem", 2, () -> openVisual(mc, "totem"));
		add("totem plus petit", 2, () -> {
			visual().totemScale = 0.4f;
			return click(mc, "btn:" + Tr.tr("visual.preview"));
		});
		add("capture totem", 12, () -> screenshot(mc, "15-totem-reduit"));
		add("nuit", 25, () -> {
			command(mc, "time set midnight");
			mc.gui.setScreen(null);
			return true;
		});
		add("capture nuit", 10, () -> {
			mc.player.setXRot(30f);
			return screenshot(mc, "16-nuit-normale");
		});
		addMenuClick(mc, "luminosité max", "render", "toggle:fullbright");
		add("capture luminosité max", 10, () -> {
			check("l'interrupteur Luminosité max fonctionne", visual().fullbright);
			return screenshot(mc, "17-nuit-luminosite-max");
		});
		add("citrouille sur la tête", 2, () -> {
			visual().fullbright = false;
			command(mc, "time set noon");
			command(mc, "item replace entity @p armor.head with minecraft:carved_pumpkin");
			return true;
		});
		add("capture citrouille", 15, () -> screenshot(mc, "17b-citrouille"));
		addMenuClick(mc, "contour de la citrouille caché", "render", "toggle:pumpkin");
		add("capture citrouille cachée", 10, () -> {
			check("l'interrupteur Citrouille fonctionne", visual().hidePumpkin);
			return screenshot(mc, "17c-citrouille-cachee");
		});
		add("blocs de redstone", 2, () -> {
			command(mc, "item replace entity @p armor.head with minecraft:air");
			visual().hidePumpkin = false;
			var server = mc.getSingleplayerServer();
			var uuid = mc.player.getUUID();
			var facing = mc.player.getDirection();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player == null) return;
				var level = player.level();
				var front = player.blockPosition().relative(facing, 3);
				var blocks = new java.util.LinkedHashMap<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState>();
				blocks.put(front.above(), net.minecraft.world.level.block.Blocks.OBSERVER.defaultBlockState());
				blocks.put(front.relative(facing.getClockWise()), net.minecraft.world.level.block.Blocks.HOPPER.defaultBlockState());
				blocks.put(front.relative(facing.getCounterClockWise()), net.minecraft.world.level.block.Blocks.DROPPER.defaultBlockState());
				blocks.put(front.relative(facing.getCounterClockWise()).above(), net.minecraft.world.level.block.Blocks.DISPENSER.defaultBlockState());
				blocks.forEach((pos, state) -> {
					REPLACED.put(pos, level.getBlockState(pos));
					level.setBlock(pos, state, 3);
				});
			});
			return true;
		});
		// Pack resté actif après un test interrompu : on part sans lui
		add("pack redstone éteint au départ", 2, () -> {
			if (ModrinthPack.REDSTONE.active()) ModrinthPack.applyAll(java.util.Map.of(ModrinthPack.REDSTONE, false));
			return true;
		});
		add("capture redstone (sans pack)", 15, () -> screenshot(mc, "17d-redstone-normal"));
		addPackSteps(mc, "pack redstone activé", "redstone");
		add("pack redstone téléchargé", 200, () -> {
			if (ModrinthPack.REDSTONE.status() == ModrinthPack.Status.DOWNLOADING) return false;
			return check("le pack Redstone Tweaks est téléchargé et activé (" + ModrinthPack.REDSTONE.status() + ")", ModrinthPack.REDSTONE.active());
		});
		add("capture redstone (avec pack)", 40, () -> screenshot(mc, "17e-redstone-pack"));
		add("pack redstone retiré", 2, () -> {
			REPLACED.forEach((pos, state) -> mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().overworld().setBlock(pos, state, 3)));
			REPLACED.clear();
			return true;
		});
		addPackSteps(mc, "pack redstone retiré (menu)", "redstone");
		add("pack redstone désactivé", 40, () -> check("la case retire le pack", !ModrinthPack.REDSTONE.active()));
		addPackSteps(mc, "pack Enchant Icons activé", "enchantIcons");
		add("pack Enchant Icons téléchargé", 200, () -> {
			ModrinthPack.Status status = ModrinthPack.ENCHANT_ICONS.status();
			if (status == ModrinthPack.Status.DOWNLOADING) return false;
			// Version du jeu que le pack ne gère pas encore : l'interrupteur doit le dire, sans rien activer
			if (status == ModrinthPack.Status.UNAVAILABLE) return check("Enchant Icons absent pour cette version : signalé", !ModrinthPack.ENCHANT_ICONS.active());
			return check("le pack Enchant Icons est téléchargé et activé (" + status + ")", ModrinthPack.ENCHANT_ICONS.active());
		});
		add("capture Enchant Icons", 40, () -> screenshot(mc, "17f-enchant-icons"));
		add("pack Enchant Icons retiré", 2, () -> {
			if (ModrinthPack.ENCHANT_ICONS.active()) ModrinthPack.applyAll(java.util.Map.of(ModrinthPack.ENCHANT_ICONS, false));
			return true;
		});
		add("pack Enchant Icons désactivé", 40, () -> check("Enchant Icons retiré", !ModrinthPack.ENCHANT_ICONS.active()));
		addPackSteps(mc, "pack NoBlockRotations activé", "noRotation");
		add("pack NoBlockRotations téléchargé", 200, () -> {
			ModrinthPack.Status status = ModrinthPack.NO_ROTATION.status();
			if (status == ModrinthPack.Status.DOWNLOADING) return false;
			if (status == ModrinthPack.Status.UNAVAILABLE) return check("NoBlockRotations absent pour cette version : signalé", !ModrinthPack.NO_ROTATION.active());
			return check("le pack NoBlockRotations est téléchargé et activé (" + status + ")", ModrinthPack.NO_ROTATION.active());
		});
		add("capture NoBlockRotations", 40, () -> screenshot(mc, "17g-no-rotation"));
		add("pack NoBlockRotations retiré", 2, () -> {
			if (ModrinthPack.NO_ROTATION.active()) ModrinthPack.applyAll(java.util.Map.of(ModrinthPack.NO_ROTATION, false));
			return true;
		});
		add("pack NoBlockRotations désactivé", 40, () -> check("NoBlockRotations retiré", !ModrinthPack.NO_ROTATION.active()));
		// Pack d'Aloria écrit dans resourcepacks/ : textures d'explosion transparentes
		addPackSteps(mc, "pack Sans explosions activé", "noExplosion");
		add("pack Sans explosions chargé", 200, () -> {
			if (ModrinthPack.NO_EXPLOSION.status() == ModrinthPack.Status.DOWNLOADING) return false;
			boolean file = java.nio.file.Files.isRegularFile(mc.gameDirectory.toPath().resolve("resourcepacks/Aloria Sans explosions.zip"));
			return check("le pack Sans explosions est écrit et activé (" + ModrinthPack.NO_EXPLOSION.status() + ", fichier " + file + ")",
				file && ModrinthPack.NO_EXPLOSION.active());
		});
		add("pack Sans explosions retiré", 40, () -> {
			ModrinthPack.applyAll(java.util.Map.of(ModrinthPack.NO_EXPLOSION, false));
			return true;
		});
		add("pack Sans explosions désactivé", 40, () -> check("Sans explosions retiré", !ModrinthPack.NO_EXPLOSION.active()));
		// Feu bas : pack en code, sans rechargement
		add("joueur en feu", 2, () -> {
			mc.gui.setScreen(null);
			command(mc, "effect give @p minecraft:fire_resistance 60 0 true");
			var server = mc.getSingleplayerServer();
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player != null) player.setRemainingFireTicks(400);
			});
			return true;
		});
		add("capture feu normal", 15, () -> {
			check("le joueur brûle", mc.player.isOnFire());
			return screenshot(mc, "17h-feu-normal");
		});
		addPackSteps(mc, "feu bas activé", "lowFire");
		add("capture feu bas", 5, () -> {
			check("la case Feu bas l'active aussitôt", visual().lowFire && ModrinthPack.LOW_FIRE.active());
			return screenshot(mc, "17i-feu-bas");
		});
		// Éléments du jeu : tableau des scores, chat et barre de boss déplacés et agrandis
		add("éléments du jeu", 2, () -> {
			mc.gui.setScreen(null);
			command(mc, "scoreboard objectives add aloria dummy \"Aloria\"");
			command(mc, "scoreboard objectives setdisplay sidebar aloria");
			command(mc, "scoreboard players set Alykell aloria 12");
			command(mc, "scoreboard players set Royer aloria 9");
			command(mc, "bossbar add aloria:test \"Test Aloria\"");
			command(mc, "bossbar set aloria:test players @a");
			command(mc, "say Bienvenue sur la partie test");
			command(mc, "say Ceci est un vrai message du chat");
			command(mc, "say Bonjour depuis l'auto-test");
			return true;
		});
		add("capture éléments à leur place", 20, () -> screenshot(mc, "20-elements-du-jeu"));
		add("éléments déplacés", 2, () -> {
			for (String id : new String[] {"scoreboard", "chat", "bossbar"}) settings(id).enabled = true;
			ModuleSettings board = settings("scoreboard");
			board.x = 0.62f;
			board.y = 0.45f;
			board.scale = 1.5f;
			ModuleSettings chat = settings("chat");
			chat.x = 0.3f;
			chat.y = 0.55f;
			chat.scale = 1.3f;
			ModuleSettings boss = settings("bossbar");
			boss.x = 0.5f;
			boss.y = 0.25f;
			boss.scale = 1.5f;
			return check("les éléments du jeu ont une transformation", GameElements.transform("scoreboard") != null
				&& GameElements.transform("chat") != null && GameElements.transform("bossbar") != null);
		});
		add("capture éléments déplacés", 5, () -> screenshot(mc, "21-elements-deplaces"));
		// Chat vide et aucun boss : le jeu ne dessine rien, le reste du HUD ne doit pas bouger
		add("éléments vides", 2, () -> {
			command(mc, "bossbar set aloria:test visible false");
			return true;
		});
		add("chat vidé", 30, () -> {
			mc.gui.hud.getChat().clearMessages(true);
			return true;
		});
		add("capture éléments vides", 5, () -> {
			check("aucune transformation oubliée, chat et boss vides (" + GameElements.open + ")", GameElements.open == 0);
			return screenshot(mc, "21b-elements-vides");
		});
		add("disposition des éléments", 2, () -> {
			mc.gui.setScreen(new HudLayoutScreen(new HudMenuScreen(null)));
			return true;
		});
		add("capture disposition des éléments", 5, () -> screenshot(mc, "22-disposition-elements"));
		add("éléments remis", 2, () -> {
			mc.gui.setScreen(null);
			for (HudModule m : AloriaHud.modules()) {
				if (m.fixedAnchor() != null) AloriaHud.config().reset(m);
			}
			command(mc, "scoreboard objectives remove aloria");
			command(mc, "bossbar remove aloria:test");
			return check("à la remise à zéro, les éléments reprennent leur place", GameElements.transform("chat") == null);
		});
		add("feu éteint", 2, () -> {
			visual().lowFire = false;
			var server = mc.getSingleplayerServer();
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player != null) player.clearFire();
			});
			return true;
		});
		add("de l'eau sur la tête", 2, () -> {
			visual().fullbright = false;
			command(mc, "time set noon");
			var server = mc.getSingleplayerServer();
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player == null) return;
				var level = player.level();
				var feet = player.blockPosition();
				for (var pos : net.minecraft.core.BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 2, 1))) {
					var immutable = pos.immutable();
					REPLACED.put(immutable, level.getBlockState(immutable));
					level.setBlock(immutable, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
				}
			});
			return openVisual(mc, "fog");
		});
		add("capture sous l'eau (normal)", 15, () -> {
			check("la caméra est sous l'eau", mc.gameRenderer.mainCamera().getFluidInCamera() == net.minecraft.world.level.material.FogType.WATER);
			return screenshot(mc, "18-eau-brouillard-normal");
		});
		add("brouillard de l'eau retiré", 2, () -> {
			visual().fogWater = 0;
			return true;
		});
		add("capture sous l'eau (sans brouillard)", 5, () -> screenshot(mc, "19-eau-sans-brouillard"));
		add("retirer l'eau", 2, () -> {
			var server = mc.getSingleplayerServer();
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var player = server.getPlayerList().getPlayer(uuid);
				if (player == null) return;
				REPLACED.forEach((pos, state) -> player.level().setBlock(pos, state, 3));
				REPLACED.clear();
			});
			mc.gui.setScreen(null);
			return true;
		});
	}

	/** Retire du monde de test les creepers et, si demandé, la TNT amorcée, pour ne rien laisser exploser */
	private static boolean removeExplosives(Minecraft mc, boolean tnt) {
		var server = mc.getSingleplayerServer();
		if (server == null) return true;
		server.execute(() -> server.getAllLevels().forEach(level -> {
			level.getEntities(net.minecraft.world.entity.EntityTypes.CREEPER, c -> true).forEach(net.minecraft.world.entity.Entity::discard);
			if (tnt) level.getEntities(net.minecraft.world.entity.EntityTypes.TNT, t -> true).forEach(net.minecraft.world.entity.Entity::discard);
		}));
		return true;
	}

	private static void add(String name, int delay, BooleanSupplier action) {
		STEPS.add(new Step(name, delay, action));
	}

	/** Mode cosmétiques : le joueur porte la cape et le chapeau d'Aloria, vus de face puis de dos (vue à la troisième personne) */
	private static void addCosmeticsSteps(Minecraft mc) {
		add("porter les cosmétiques", 20, () -> {
			mc.gui.setScreen(null);
			fr.alykell.aloria.hud.cosmetics.Cosmetics.wear(mc.player.getUUID(), "aloria_cape", "pumpkin_hat");
			mc.player.setXRot(10f);
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
			return true;
		});
		add("capture de face", 40, () -> screenshot(mc, "30-cosmetiques-face"));
		add("vue de dos", 2, () -> {
			// Demi-tour : la caméra passe du côté dégagé (celui de la vue de face)
			mc.player.setYRot(mc.player.getYRot() + 180f);
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			return true;
		});
		add("capture de dos", 20, () -> screenshot(mc, "31-cosmetiques-dos"));
		add("fin", 5, () -> {
			log("TERMINÉ : cosmétiques");
			mc.stop();
			return true;
		});
	}

	/** Mode « menu seul » : teste le menu depuis l'écran titre, sans partie (ex. autre version du jeu) */
	private static boolean menuOnly() {
		return System.getProperty("aloriahud.selftest.menu") != null;
	}

	private static void addMenuSteps(Minecraft mc) {
		add("menu depuis l'écran titre", 0, () -> {
			mc.gui.setScreen(new HudMenuScreen(mc.gui.screen()));
			return true;
		});
		add("capture du menu", 10, () -> {
			check("le menu des modules s'ouvre", mc.gui.screen() instanceof HudMenuScreen);
			return screenshot(mc, "m1-menu");
		});
		add("onglet PvP", 2, () -> click(mc, "tab:pvp"));
		add("activer Effets", 2, () -> click(mc, "toggle:effects"));
		add("Effets activé", 2, () -> check("le bouton Activé de la carte Effets fonctionne", settings("effects").enabled));
		add("réglages d'Armure", 2, () -> click(mc, "gear:armor"));
		add("capture réglages", 5, () -> screenshot(mc, "m2-reglages"));
		add("sélecteur de couleur", 2, () -> click(mc, "pick:text"));
		add("couleur jaune", 3, () -> click(mc, "preset:3"));
		add("couleur appliquée", 2, () -> check("le sélecteur change la couleur", settings("armor").color == Theme.PALETTE[3]));
		add("capture sélecteur", 3, () -> screenshot(mc, "m3-selecteur"));
		add("valider", 2, () -> click(mc, "btn:OK"));
		add("fermer", 2, () -> click(mc, "btn:✕"));
		add("fin", 10, () -> {
			check("✕ ferme le menu", !(mc.gui.screen() instanceof AloriaScreen));
			log(failures == 0 ? "TERMINÉ : tout est OK" : "TERMINÉ : " + failures + " échec(s)");
			mc.stop();
			return true;
		});
	}

	/** Version sans monde de test : on clique une fois sur « Jouer la démo » depuis l'écran titre */
	private static boolean demoClicked;

	private static void startDemo(Minecraft mc) {
		if (mc.gui.overlay() != null) return;
		// Premier lancement d'une version : écran d'accessibilité avant l'écran titre
		if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
			log("premier lancement : écran d'accessibilité passé");
			mc.options.onboardAccessibility = false;
			mc.options.save();
			mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
			return;
		}
		if (demoClicked || !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen title)) return;
		String label = net.minecraft.network.chat.Component.translatable("menu.playdemo").getString();
		for (AbstractWidget w : Screens.getWidgets(title)) {
			if (!w.getMessage().getString().equals(label)) continue;
			log("écran titre : lancement de la démo");
			demoClicked = true;
			clickAt(mc, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
			return;
		}
	}

	public static void tick(Minecraft mc) {
		if (STEPS.isEmpty()) return;
		if (!menuOnly() && mc.level == null) {
			startDemo(mc);
			return;
		}
		if (!menuOnly() && (mc.player == null || mc.level == null)) return;
		// Écran de chargement (ressources) : les clics y sont ignorés
		if (mc.gui.overlay() != null) return;
		mc.options.pauseOnLostFocus = false;
		// Laisse le monde se charger (et ferme l'écran d'intro de la démo)
		if (inWorldTicks++ < 100) {
			// Joueur mort lors d'un test précédent : on le fait réapparaître
			if (inWorldTicks == 40 && mc.player != null && mc.player.isDeadOrDying()) mc.player.respawn();
			if (inWorldTicks == 60 && mc.gui.screen() != null) mc.gui.setScreen(null);
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		Step step = STEPS.poll();
		if (retries == 0) log("étape : " + step.name());
		try {
			if (!step.action().getAsBoolean()) {
				// Zone pas encore dessinée (jeu lent) : on réessaie au tick suivant
				if (++retries < MAX_RETRIES) {
					STEPS.addFirst(step);
					return;
				}
				log("ÉCHEC : zone introuvable " + lastMissing);
				failures++;
			}
			retries = 0;
		} catch (Exception e) {
			retries = 0;
			failures++;
			AloriaHud.LOGGER.error("[selftest] ÉCHEC (exception) à l'étape " + step.name(), e);
		}
		if (!STEPS.isEmpty()) wait = STEPS.peek().delay();
	}

	// ---------------------------------------------------------------- captures de tous les menus (-Daloriahud.selftest.mockup=1)

	private static int shotNumber;
	private static int savedScale;
	private static net.minecraft.client.tutorial.TutorialSteps savedTutorial;

	private static void shot(Minecraft mc, String name) {
		String file = String.format("%02d-%s", ++shotNumber, name);
		// Attend la fin du fondu d'ouverture (le jeu peut tourner à 10 images par seconde pendant les captures)
		add("capture " + file, 6, () -> mc.gui.screen() instanceof fr.alykell.aloria.hud.screen.AloriaScreen s && !s.settled()
			? false : screenshot(mc, file));
	}

	/** Souris dans un coin : rien n'est survolé */
	private static void away(Minecraft mc) {
		add("souris à l'écart", 2, () -> {
			moveTo(mc, 1, 1);
			return true;
		});
	}

	private static void menu(Minecraft mc, String category, String module) {
		add("menu " + category, 3, () -> {
			HudModule m = module == null ? null : AloriaHud.modules().stream().filter(x -> x.id().equals(module)).findFirst().orElseThrow();
			mc.gui.setScreen(m == null ? new HudMenuScreen(null).category(category) : new HudMenuScreen(null, m));
			return true;
		});
		away(mc);
	}

	private static void hover(Minecraft mc, java.util.function.Supplier<String> zone) {
		add("survol", 4, () -> {
			String id = zone.get();
			lastMissing = id;
			int[] c = mc.gui.screen() instanceof AloriaScreen screen ? screen.hitCenter(id) : null;
			if (c == null) return false;
			moveTo(mc, c[0], c[1]);
			return true;
		});
	}

	private static void scale(Minecraft mc, int scale) {
		add("interface " + scale, 4, () -> {
			mc.gui.setScreen(null);
			mc.options.guiScale().set(scale);
			//#if MC >= 260000
			mc.resizeGui();
			//#else
			//$$ mc.resizeDisplay();
			//#endif
			return true;
		});
	}

	private static void scrollDown(Minecraft mc) {
		// Le défilement est borné par la hauteur connue au dernier dessin : attendre que le menu soit dessiné
		add("menu dessiné", 20, () -> true);
		add("défiler", 20, () -> {
			if (mc.gui.screen() instanceof HudMenuScreen menu) menu.mouseScrolled(0, 0, 0, -60);
			return true;
		});
	}

	private static void search(Minecraft mc, String text) {
		add("chercher " + text, 3, () -> {
			for (var child : mc.gui.screen().children()) {
				if (child instanceof net.minecraft.client.gui.components.EditBox box) {
					box.setValue(text);
					mc.gui.screen().setFocused(box);
				}
			}
			return true;
		});
	}

	private static void addMockupSteps(Minecraft mc) {
		add("préparation", 0, () -> {
			savedScale = mc.options.guiScale().get();
			savedTutorial = mc.options.tutorialStep;
			mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
			command(mc, "time set noon");
			command(mc, "weather clear");
			for (String id : new String[] {"fps", "coords", "keystrokes", "armor", "look", "gameclock", "scoreboard"}) settings(id).enabled = true;
			for (int c : new int[] {0xFFFFD166, 0xFF7BE495, 0xFFFF9EC7, 0xFF5CC8E0}) AloriaHud.config().global().addRecentColor(c);
			mc.player.setXRot(12f);
			// Vrais éléments du jeu pour les aperçus : tableau des scores, barre de boss, messages
			command(mc, "scoreboard objectives add aloriatest dummy \"Partie test\"");
			command(mc, "scoreboard objectives setdisplay sidebar aloriatest");
			command(mc, "scoreboard players set Alykell aloriatest 42");
			command(mc, "scoreboard players set Royer aloriatest 17");
			command(mc, "bossbar add aloria:test \"Vague 3\"");
			command(mc, "bossbar set aloria:test color blue");
			command(mc, "bossbar set aloria:test value 70");
			command(mc, "bossbar set aloria:test players @a");
			command(mc, "say Bienvenue sur la partie test");
			command(mc, "say Ceci est un vrai message du chat");
			return true;
		});
		add("plein écran", 40, () -> {
			fullscreen(mc, true);
			return true;
		});
		scale(mc, 2);
		add("temps que les bulles partent", 100, () -> true);
		menu(mc, "all", null);
		shot(mc, "menu-tous");
		scrollDown(mc);
		shot(mc, "menu-tous-bas");
		String[][] categories = {{"info", "infos"}, {"pvp", "pvp"}, {"render", "rendu"}, {"game", "ecran-du-jeu"}, {"packs", "packs"}, {"general", "general"}};
		for (String[] c : categories) {
			menu(mc, c[0], null);
			shot(mc, "menu-" + c[1]);
			if (c[0].equals("packs")) {
				add("cocher Low Fire", 3, () -> {
					if (click(mc, "pack:lowFire")) return true;
					HudMenuScreen menu = (HudMenuScreen) mc.gui.screen();
					menu.mouseScrolled(0, 0, 0, -1);
					return false;
				});
				away(mc);
				shot(mc, "menu-packs-a-appliquer");
				// Décoché avant de sortir : rien n'est appliqué
				add("décocher Low Fire", 3, () -> click(mc, "pack:lowFire"));
			}
		}
		menu(mc, "info", "fps");
		shot(mc, "reglages-fps");
		menu(mc, "info", "look");
		shot(mc, "reglages-bloc-vise-haut");
		scrollDown(mc);
		shot(mc, "reglages-bloc-vise-bas");
		menu(mc, "game", "scoreboard");
		shot(mc, "reglages-scoreboard");
		menu(mc, "pvp", "explosions");
		shot(mc, "reglages-chrono-explosion");
		menu(mc, "info", "fps");
		add("couleur du texte", 4, () -> click(mc, "pick:text"));
		away(mc);
		shot(mc, "selecteur-couleur-texte");
		menu(mc, "info", "fps");
		add("couleur de la bordure", 4, () -> click(mc, "pick:border"));
		away(mc);
		shot(mc, "selecteur-couleur-bordure");
		menu(mc, "all", null);
		search(mc, "ch");
		shot(mc, "recherche-resultats");
		search(mc, "xyz");
		shot(mc, "recherche-sans-resultat");
		String[][] sections = {{"hands", "mains-principale"}, {"off", "mains-secondaire"}, {"shield", "bouclier"}, {"totem", "totem"}, {"fog", "brouillard"}};
		for (String[] c : sections) {
			add("rendu " + c[1], 3, () -> {
				mc.gui.setScreen(new fr.alykell.aloria.hud.screen.VisualScreen(new HudMenuScreen(null).category("render"), c[0].equals("off") ? "hands" : c[0]));
				return true;
			});
			if (c[0].equals("off")) add("main secondaire", 4, () -> click(mc, "hand:off"));
			away(mc);
			shot(mc, "rendu-" + c[1]);
		}
		menu(mc, "all", null);
		add("disposition", 4, () -> click(mc, "btn:" + Tr.tr("menu.layout")));
		away(mc);
		shot(mc, "disposition");
		add("choisir un module", 4, () -> {
			var b = moduleBounds(mc, "coords");
			return clickAt(mc, b.x() + b.width() / 2.0, b.y() + b.height() / 2.0);
		});
		away(mc);
		shot(mc, "disposition-module-choisi");
		add("saisir un module", 4, () -> {
			var b = moduleBounds(mc, "coords");
			moveTo(mc, b.x() + 5, b.y() + 5);
			button(mc, true);
			return true;
		});
		add("glisser vers le centre", 3, () -> {
			var b = moduleBounds(mc, "coords");
			double x = (mc.getWindow().getGuiScaledWidth() - b.width()) / 2.0 + 7;
			moveTo(mc, x, 150);
			//#if MC >= 12109
			((HudLayoutScreen) mc.gui.screen()).mouseDragged(new MouseButtonEvent(x, 150, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), 0, 0);
			//#else
			//$$ ((HudLayoutScreen) mc.gui.screen()).mouseDragged(x, 150, InputConstants.MOUSE_BUTTON_LEFT, 0, 0);
			//#endif
			return true;
		});
		add("capture glisser", 1, () -> screenshot(mc, String.format("%02d-disposition-glisser", 26)));
		shotNumber++;
		add("relâcher", 2, () -> {
			button(mc, false);
			return true;
		});
		menu(mc, "info", null);
		hover(mc, () -> "gear:speed");
		shot(mc, "survol-carte");
		hover(mc, () -> "btn:" + Tr.tr("menu.layout"));
		shot(mc, "survol-bouton-accent");
		hover(mc, () -> "tab:render");
		shot(mc, "survol-categorie");
		menu(mc, "info", "fps");
		hover(mc, () -> "btn:" + Tr.tr("menu.reset"));
		shot(mc, "survol-bouton");
		add("menu Échap", 4, () -> {
			mc.gui.setScreen(new PauseScreen(true));
			return true;
		});
		away(mc);
		shot(mc, "menu-echap");
		for (int n : new int[] {3, 4}) {
			scale(mc, n);
			menu(mc, "all", null);
			shot(mc, "menu-tous-interface-" + n);
			menu(mc, "info", "look");
			shot(mc, "reglages-interface-" + n + (n == 4 ? "-haut" : ""));
			if (n == 4) {
				scrollDown(mc);
				shot(mc, "reglages-interface-4-bas");
			}
		}
		// Modules en jeu (interface 2, comme la maquette 23)
		scale(mc, 2);
		add("retour en jeu", 10, () -> {
			mc.gui.setScreen(null);
			// Comme une nouvelle installation : places et style par défaut, tous les modules affichés
			for (HudModule m : AloriaHud.modules()) {
				AloriaHud.config().reset(m);
				AloriaHud.config().get(m).enabled = m.placeable() && !(m instanceof fr.alykell.aloria.hud.module.GameElementModule);
			}
			return true;
		});
		shot(mc, "hud-en-jeu");
		add("éléments de test retirés", 3, () -> {
			command(mc, "scoreboard objectives remove aloriatest");
			command(mc, "bossbar remove aloria:test");
			return true;
		});
		add("réglages du jeu remis", 3, () -> {
			fullscreen(mc, false);
			mc.gui.setScreen(null);
			mc.options.guiScale().set(savedScale);
			mc.getTutorial().setStep(savedTutorial);
			return true;
		});
		add("fin", 5, () -> {
			log("TERMINÉ : " + shotNumber + " captures, " + failures + " échec(s)");
			mc.stop();
			return true;
		});
	}

	private static HudRenderer.Bounds moduleBounds(Minecraft mc, String id) {
		HudModule m = AloriaHud.modules().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
		return HudRenderer.bounds(mc, m, settings(id), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), true);
	}

	// ---------------------------------------------------------------- mesure des FPS (-Daloriahud.selftest.perf=1)

	private static int savedLimit;
	private static boolean savedVsync;
	//#if MC >= 12102
	private static net.minecraft.client.InactivityFpsLimit savedInactivity;
	//#endif
	private static long perfFrom;
	private static long perfFrames;

	private static void fullscreen(Minecraft mc, boolean on) {
		//#if MC >= 260300
		mc.getWindow().setFullscreen(on);
		//#else
		//$$ if (mc.getWindow().isFullscreen() != on) mc.getWindow().toggleFullScreen();
		//#endif
	}

	/** FPS moyens pendant huit secondes, sans limite ni synchronisation verticale */
	private static void measure(Minecraft mc, String what) {
		add("stabiliser " + what, 60, () -> true);
		add("mesurer " + what, 0, () -> {
			perfFrom = System.nanoTime();
			perfFrames = HudRenderer.frames;
			return true;
		});
		add("fin de mesure " + what, 160, () -> {
			double seconds = (System.nanoTime() - perfFrom) / 1e9;
			double fps = (HudRenderer.frames - perfFrames) / seconds;
			log(String.format(java.util.Locale.ROOT, "FPS %s : %.1f (%.2f ms)", what, fps, 1000 / fps));
			return true;
		});
	}

	private static void addPerfSteps(Minecraft mc) {
		add("préparation", 0, () -> {
			savedScale = mc.options.guiScale().get();
			savedLimit = mc.options.framerateLimit().get();
			savedVsync = mc.options.enableVsync().get();
			//#if MC >= 12102
			savedInactivity = mc.options.inactivityFpsLimit().get();
			mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
			//#endif
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
			command(mc, "time set noon");
			command(mc, "weather clear");
			for (HudModule m : AloriaHud.modules()) AloriaHud.config().get(m).enabled = !m.id().equals("chat") && !m.id().equals("bossbar");
			mc.player.setXRot(12f);
			fullscreen(mc, true);
			return true;
		});
		scale(mc, 2);
		add("chargement du monde", 300, () -> true);
		for (int i = 1; i <= 2; i++) {
			add("jeu", 5, () -> {
				mc.gui.setScreen(null);
				return true;
			});
			measure(mc, "en jeu, tous les modules (" + i + ")");
			menu(mc, "all", null);
			measure(mc, "menu Tous (" + i + ")");
			menu(mc, "info", "look");
			measure(mc, "menu réglages (" + i + ")");
		}
		add("réglages du jeu remis", 3, () -> {
			mc.gui.setScreen(null);
			fullscreen(mc, false);
			mc.options.guiScale().set(savedScale);
			mc.options.framerateLimit().set(savedLimit);
			mc.options.enableVsync().set(savedVsync);
			//#if MC >= 12102
			mc.options.inactivityFpsLimit().set(savedInactivity);
			//#endif
			return true;
		});
		add("fin", 5, () -> {
			log("TERMINÉ : mesures");
			mc.stop();
			return true;
		});
	}
}
