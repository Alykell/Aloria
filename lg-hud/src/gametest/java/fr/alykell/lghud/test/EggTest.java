package fr.alykell.lghud.test;

import fr.alykell.lghud.Egg;
import fr.alykell.lghud.EggBar;
import fr.alykell.lghud.mixin.BossOverlayAccessor;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.chat.Component;

/** Barre du haut construite comme celle de Lostgard (polices de src/gametest/resources), messages, menu et texte flottant relevés sur le serveur. */
public class EggTest implements FabricClientGameTest {
	private static final String EGG = "\"minecraft:custom_name\":\"Oeuf magique\",\"minecraft:item_model\":\"minecraft:turtle_egg\","
		+ "\"minecraft:custom_data\":{itemsadder:{namespace:\"myitems\",id:\"enchanchouette_egg\"}}";
	private static final String SHORT = "\ue2f6\ue2f0\ue200\ue2f3412\ue2f1\ue2f7\ue2f6\ue2f0\ue201\ue2f35M\ue2f1\ue2f7";
	private static final String LONG = SHORT + "\ue2f6\ue2f0\ue206\ue2f398/100\ue2f1\ue2f7\ue2f6\ue2f0\ue203\ue2f31h51min\ue2f1\ue2f7\ue2f6\ue2f0\ue205\ue2f314:59\ue2f1\ue2f7";

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(20);
			String player = context.computeOnClient(mc -> mc.player.getGameProfile().name());
			run(world, "bossbar add lg:hud \"\"");
			run(world, "bossbar set lg:hud color yellow");
			run(world, "bossbar set lg:hud players @a");
			bar(context, world, LONG);
			expect(context, "aucun œuf", null);

			// Un joueur qui recopie le message ne compte pas
			run(world, "tellraw @s \"\\u26a0 Joueur \\u2022 L'éclosion de Oeuf de Griffor commence ! Temps estimé : 47m 59s.\"");
			context.waitTicks(5);
			expect(context, "faux message", null);

			menu(context, world, "{Slot:13b,id:\"minecraft:paper\",count:1,components:{" + EGG + "}}");
			run(world, "tellraw @s \"\\u8ba4 L'éclosion de Oeuf de Enchanchouette commence ! Temps estimé : 47m 59s.\"");
			context.waitTicks(5);
			expect(context, "départ", "48min");
			context.takeScreenshot("oeuf-barre-longue");
			bar(context, world, SHORT);
			expect(context, "barre courte", "48min");
			context.takeScreenshot("oeuf-barre-courte");

			run(world, "tellraw @s \"\\u8ba4 L'éclosion est maintenant 2x plus rapide !\"");
			context.waitTicks(5);
			expect(context, "accélérée", "24min");

			context.runOnClient(mc -> Egg.restart());
			context.waitTicks(3);
			expect(context, "jeu relancé", "24min");

			menu(context, world, "{Slot:13b,id:\"minecraft:paper\",count:1,components:{" + EGG + ",\"minecraft:lore\":[\"Lancée par " + player
				+ " le 22/12 à 20h30\",\"\\u94f6 Éclosion dans : 1h 04m 10s (22/12 à 21h18)\"]}}");
			expect(context, "menu", "1h05min");
			menu(context, world, "{Slot:13b,id:\"minecraft:paper\",count:1,components:{" + EGG + ",\"minecraft:lore\":[\"Lancée par UnAutre le 22/12 à 20h30\",\"Éclosion dans : 10m 10s (22/12 à 21h18)\"]}}");
			expect(context, "œuf d'un autre", "1h05min");

			run(world, "summon minecraft:text_display ~ ~2 ~1 {text:\"Éclosion de " + player + "\\n12m 30s\"}");
			run(world, "summon minecraft:text_display ~1 ~2 ~1 {text:\"Éclosion de UnAutre\\n3m 30s\"}");
			context.waitTicks(30);
			expect(context, "texte flottant", "13min");
			run(world, "execute as @e[type=minecraft:text_display,limit=1,sort=nearest] run data merge entity @s {text:\"Prêt à éclore !\\nFamilier de " + player + "\"}");
			context.waitTicks(30);
			// Les fonds du test n'ont pas de « P » : repli sur 0min
			expect(context, "prêt", "0min");
			run(world, "kill @e[type=minecraft:text_display]");
			context.waitTicks(100);
			expect(context, "récupéré", null);
			System.out.println("[lghud-test] oeuf OK");
		}
	}

	/** Le nom de la barre de boss tel que Lostgard l'envoie : 4 couches de même largeur, centrées et ramenées à zéro */
	private static void bar(ClientGameTestContext context, TestSingleplayerContext world, String line) {
		int width = context.computeOnClient(mc -> mc.font.width(Component.literal(line).withStyle(s -> s.withFont(
			new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.parse("mythichud:layout/lostgard-layout/fonts/lostgard-ligne/texte"))))));
		StringBuilder json = new StringBuilder("[\"\"");
		for (String layer : new String[]{"fond-b", "fond-a", "ombre", "texte"}) {
			json.append(",{text:\"\",shadow_color:0,extra:[{text:\"").append((char) (0xF000 + width / 2)).append("\",font:\"mythichud:spaces\",extra:[{text:\"").append(line)
				.append("\",color:\"").append(layer.equals("ombre") ? "#3F3F3F" : "white").append("\",font:\"mythichud:layout/lostgard-layout/fonts/lostgard-ligne/").append(layer).append("\"}]},{text:\"")
				.append((char) (0xF000 + width - width / 2)).append("\",font:\"mythichud:spaces\"}]}");
		}
		run(world, "bossbar set lg:hud name " + json + "]");
		context.waitTicks(5);
	}

	private static void menu(ClientGameTestContext context, TestSingleplayerContext world, String item) {
		run(world, "setblock ~ ~ ~2 minecraft:air");
		run(world, "setblock ~ ~ ~2 minecraft:chest{Items:[" + item + "]}");
		context.waitTicks(3);
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			player.openMenu((net.minecraft.world.MenuProvider) player.level().getBlockEntity(player.blockPosition().offset(0, 0, 2)));
		});
		context.waitTicks(10);
		context.runOnClient(mc -> mc.player.closeContainer());
		context.waitTicks(5);
	}

	private static void run(TestSingleplayerContext world, String command) {
		world.getServer().runCommand("execute as @p at @s run " + command);
	}

	/** Temps affiché dans les 4 couches, largeur totale toujours nulle, et place de l'icône dans l'écran */
	private static void expect(ClientGameTestContext context, String step, String label) {
		String problem = context.computeOnClient(mc -> {
			Component name = ((BossOverlayAccessor) mc.gui.hud.getBossOverlay()).lghud$events().values().iterator().next().getName();
			Component shown = EggBar.decorate(name);
			if (label == null) return shown == name ? null : "barre modifiée : " + shown.getString();
			String text = shown.getString();
			if (text.split("\ue2f3" + label + "\ue2f1", -1).length != 5) return "temps absent : " + text.replaceAll("[^ -~]", "?");
			if (mc.font.width(shown) != 0 || mc.font.width(name) != 0) return "largeur " + mc.font.width(name) + " puis " + mc.font.width(shown);
			EggBar.Place place = EggBar.place();
			if (place == null || place.x() < 0 || place.y() != 1 || place.width() != 12 || place.height() != 12) return "place " + place;
			return null;
		});
		if (problem != null) throw new AssertionError("Étape « " + step + " » : " + problem);
	}
}
