package fr.alykell.lghud.test;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.aloria.hud.module.HudModule;
import fr.alykell.aloria.hud.screen.HudMenuScreen;
import fr.alykell.lghud.Egg;
import fr.alykell.lghud.Options;
import fr.alykell.lghud.Pets;
import fr.alykell.lghud.PetsPanel;
import fr.alykell.lghud.mixin.HudTitleAccessor;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Panneau des familiers (chat, menu de la niniche, relance du jeu) et gros messages quand c'est fini. */
public class PanelTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(20);
			String player = context.computeOnClient(mc -> mc.player.getGameProfile().name());
			context.runOnClient(mc -> {
				java.io.File[] files = fr.alykell.lghud.LgHud.folder().toFile().listFiles((dir, name) -> name.startsWith("familiers-") || name.startsWith("oeuf-"));
				if (files != null) for (java.io.File file : files) file.delete();
				Pets.restart();
				Egg.restart();
				Options options = Options.get();
				if (options.tripAlert || options.kennelAlert || options.eggAlert || options.alertSound) throw new AssertionError("Messages activés au départ");
				if (AloriaHud.config().get(panel()).enabled) throw new AssertionError("Panneau activé au départ");
				AloriaHud.config().get(panel()).enabled = true;
			});
			// Scoreboard de Lostgard, tel que relevé
			EggTest.run(world, "scoreboard objectives add lg dummy \"\"");
			line(world, 15, "       \u5f3c");
			line(world, 14, "");
			line(world, 13, "Vous n'avez plus de quêtes");
			line(world, 12, "en cours ! Faites /quests");
			EggTest.run(world, "scoreboard objectives setdisplay sidebar lg");
			context.waitTicks(5);
			replacing(context, "scoreboard normal", false);
			expect(context, "rien");

			chat(context, world, "Vos familiers Griffor et Minhoue partent ensemble en expédition vers Forêt ancestrale (8h) !");
			chat(context, world, "Votre familier Krakyss part en expédition vers Volcan ardent (2h) !");
			chat(context, world, "L'éclosion de Oeuf de Griffor commence ! Temps estimé : 47m 59s.");
			String eggRow = "Éclosion : [oeuf] 48min";
			expect(context, "départs", "Expéditions :", K, GM, eggRow);
			replacing(context, "à la place du scoreboard", true);

			// Menu de l'inkubatar : confiture et poudre
			EggTest.menu(context, world, "{Slot:13b,id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_name\":\"Oeuf magique\",\"minecraft:item_model\":\"minecraft:turtle_egg\","
				+ "\"minecraft:custom_data\":{itemsadder:{namespace:\"myitems\",id:\"griffor_egg\"}},\"minecraft:lore\":[\"Lancée par " + player
				+ " le 22/12 à 20h30\",\"Éclosion dans : 47m 50s (22/12 à 21h18)\",\"Confiture magique : 8\",\"Poudre shiny : true\"]}}");
			eggRow = "Éclosion : [oeuf] 48min (+8 [confiture] & 1 [poudre])";
			expect(context, "inkubatar", "Expéditions :", K, GM, eggRow);

			// Menu de la niniche : deux familiers à nous et un d'un autre joueur
			kennel(context, world, pet(10, "Enchanchouette", player, 63, 50) + "," + pet(12, "Solaroi", player, 21, 83) + "," + pet(14, "Minhoue", "UnAutre", 5, 96));
			String rest = "  [solaroi_sprite_epic] 83/100  [enchanchouette_sprite_epic] 50/100";
			String[] all = {"Expéditions :", K, GM, "Niniche :", rest, eggRow};
			expect(context, "niniche", all);
			kennel(context, world, pet(14, "Minhoue", "UnAutre", 5, 96));
			expect(context, "niniche d'un autre", all);
			// Le texte flottant recale le dernier réveil sans perdre les noms ni l'énergie
			EggTest.run(world, "summon minecraft:text_display ~-1 ~2 ~1 {Tags:[\"nin\"],text:\"Niniche de " + player + "\\n2 au repos • 59m 30s\"}");
			context.waitTicks(30);
			expect(context, "texte flottant", all);
			EggTest.run(world, "kill @e[tag=nin]");
			context.waitTicks(10);
			context.runOnClient(mc -> {
				Pets.restart();
				Egg.restart();
			});
			context.waitTicks(3);
			expect(context, "jeu relancé", all);
			context.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(true));
			context.waitTicks(3);
			context.takeScreenshot("panneau-familiers");
			context.runOnClient(mc -> {
				var settings = AloriaHud.config().get(panel());
				for (int[] size : new int[][]{{640, 360}, {427, 240}, {960, 540}}) {
					var b = fr.alykell.aloria.hud.HudRenderer.bounds(mc, panel(), settings, size[0], size[1], false);
					if (b.y() != size[1] / 2 - 46 - 23) throw new AssertionError("Place " + b + " pour " + size[1]);
				}
				settings.y = 0.1f;
				var b = fr.alykell.aloria.hud.HudRenderer.bounds(mc, panel(), settings, 640, 360, false);
				if (b.y() != 36) throw new AssertionError("Déplacé par le joueur, revenu en " + b);
				settings.x = settings.y = -1;
			});
			// Devant les quêtes, jamais devant un événement
			line(world, 13, "Classement de l'événement");
			line(world, 12, "1. Joueur");
			context.waitTicks(5);
			replacing(context, "événement", false);
			context.takeScreenshot("evenement-prioritaire");
			line(world, 13, "Vous n'avez plus de quêtes");
			context.waitTicks(5);
			replacing(context, "retour", true);
			context.runOnClient(mc -> mc.gui.setScreen(new HudMenuScreen(null)));
			context.waitTicks(30);
			context.takeScreenshot("panneau-menu-aloria");
			context.runOnClient(mc -> mc.gui.setScreen(null));

			// Messages coupés : rien à l'écran
			chat(context, world, "Votre familier Golemort part en expédition vers Toundra glaciale (1s) !");
			context.waitTicks(40);
			title(context, "messages coupés", null, null);
			chat(context, world, "Vous avez récupéré la récolte de Golemort ! Votre familier revient dans votre inventaire.");
			expect(context, "récolte de la bonne expédition", all);

			context.runOnClient(mc -> {
				Options options = Options.get();
				options.tripAlert = options.kennelAlert = options.eggAlert = options.alertSound = true;
			});
			chat(context, world, "Vos familiers Golemort et Griffor partent ensemble en expédition vers Toundra glaciale (2s) !");
			title(context, "pas encore rentrée", null, null);
			context.waitTicks(45);
			title(context, "expédition", "Expédition rentrée !", "Golemort et Griffor • Toundra glaciale");
			context.takeScreenshot("message-expedition");
			chat(context, world, "Vous avez récupéré la récolte de Golemort ! Votre familier revient dans votre inventaire.");
			// Un titre à la fois : l'œuf attend la fin du premier
			chat(context, world, "L'éclosion de Oeuf de Minhoue commence ! Temps estimé : 1s.");
			context.waitTicks(25);
			title(context, "premier titre gardé", "Expédition rentrée !", "Golemort et Griffor • Toundra glaciale");
			context.waitTicks(60);
			title(context, "œuf", "Prêt à éclore !", "Oeuf de Minhoue");
			context.takeScreenshot("message-oeuf");
			context.waitTicks(100);
			title(context, "titres finis", null, null);

			EggTest.run(world, "summon minecraft:text_display ~-1 ~2 ~1 {Tags:[\"nin\"],text:\"Niniche de " + player + "\\n2 au repos • 2s\"}");
			context.waitTicks(25);
			EggTest.run(world, "kill @e[tag=nin]");
			context.waitTicks(50);
			title(context, "niniche", "Repos terminé !", null);
			context.waitTicks(110);
			title(context, "un seul message", null, null);

			// Découvert déjà fini en arrivant sur l'île : dans le panneau, sans message
			context.runOnClient(mc -> {
				for (java.io.File file : fr.alykell.lghud.LgHud.folder().toFile().listFiles((dir, name) -> name.startsWith("familiers-") || name.startsWith("oeuf-"))) file.delete();
				Pets.restart();
				Egg.restart();
			});
			EggTest.run(world, "summon minecraft:text_display ~ ~2 ~1 {text:\"Récolte prête !\\nExpéditions de " + player + "\"}");
			EggTest.run(world, "summon minecraft:text_display ~1 ~2 ~1 {text:\"Prêt à éclore !\\nFamilier de " + player + "\"}");
			EggTest.run(world, "summon minecraft:text_display ~-1 ~2 ~1 {text:\"Repos terminé !\\nFamiliers de " + player + "\"}");
			context.waitTicks(130);
			expect(context, "déjà fini", "Expéditions :", "  - Expédition : Rentrée !", "Niniche :", "  [?] 100/100", "Éclosion : [oeuf] Prêt !");
			title(context, "déjà fini, sans message", null, null);
			context.runOnClient(mc -> {
				Options options = Options.get();
				options.tripAlert = options.kennelAlert = options.eggAlert = options.alertSound = false;
				AloriaHud.config().get(panel()).enabled = false;
			});
			System.out.println("[lghud-test] panneau OK");
		}
	}

	private static final String K = "  - Désertique → [krakyss_sprite_rare] : 2h00min";
	private static final String GM = "  - Verdoyant → [griffor_sprite_rare][minhoue_sprite_rare] : 8h00min";

	private static void line(TestSingleplayerContext world, int score, String text) {
		EggTest.run(world, "scoreboard players set l" + score + " lg " + score);
		EggTest.run(world, "scoreboard players display name l" + score + " lg \"" + text + "\"");
	}

	private static void replacing(ClientGameTestContext context, String step, boolean expected) {
		if (context.computeOnClient(PetsPanel::replacing) != expected) throw new AssertionError("Étape « " + step + " » : scoreboard du serveur " + (expected ? "resté" : "caché"));
	}

	private static HudModule panel() {
		return AloriaHud.modules().stream().filter(m -> m instanceof PetsPanel).findFirst().orElseThrow();
	}

	private static void chat(ClientGameTestContext context, TestSingleplayerContext world, String text) {
		EggTest.run(world, "tellraw @s \"\\u8ba4 " + text + "\"");
		context.waitTicks(5);
	}

	private static String pet(int slot, String name, String owner, int minutes, int energy) {
		String end = ZonedDateTime.now(ZoneId.of("Europe/Paris")).plusMinutes(minutes).format(DateTimeFormatter.ofPattern("dd/MM à HH'h'mm"));
		return "{Slot:" + slot + "b,id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_name\":\"" + name + " (au repos)\",\"minecraft:custom_data\":{itemsadder:{namespace:\"myitems\",id:\"" + name.toLowerCase() + "_sprite_epic\"}},\"minecraft:lore\":[\"Énergie: " + energy + " / 100\",\"Régénération: +0.8 énergie/minute\","
			+ "\"Repos terminé: le " + end + "\",\"Déposé par " + owner + " le 22/12 à 21h59\"]}}";
	}

	private static void kennel(ClientGameTestContext context, TestSingleplayerContext world, String pets) {
		EggTest.menu(context, world, pets + ",{Slot:26b,id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_name\":\"Booster le repos x2\"}}");
	}

	private static void expect(ClientGameTestContext context, String step, String... rows) {
		List<String> shown = context.computeOnClient(mc -> PetsPanel.rows());
		if (!shown.equals(List.of(rows))) throw new AssertionError("Étape « " + step + " » : attendu " + List.of(rows) + ", affiché " + shown);
	}

	private static void title(ClientGameTestContext context, String step, String title, String detail) {
		String problem = context.computeOnClient(mc -> {
			HudTitleAccessor hud = (HudTitleAccessor) mc.gui.hud;
			boolean shown = hud.lghud$titleTime() > 0;
			if (title == null) return shown ? "titre affiché : " + hud.lghud$title().getString() : null;
			if (!shown) return "aucun titre";
			// Fenêtre de test étroite : le titre passe en sous-titre
			String big = hud.lghud$title().getString();
			String small = hud.lghud$subtitle().getString();
			if (big.isEmpty() ? small.equals(title) : big.equals(title) && (detail == null || small.equals(detail))) return null;
			return "« " + big + " » / « " + small + " »";
		});
		if (problem != null) throw new AssertionError("Étape « " + step + " » : " + problem);
	}
}
