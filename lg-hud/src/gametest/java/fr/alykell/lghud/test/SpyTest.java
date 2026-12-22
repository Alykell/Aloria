package fr.alykell.lghud.test;

import fr.alykell.lghud.LgHud;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Un monde solo où des commandes imitent ce qu'envoie Lostgard ; vérifie que l'espion a tout noté. */
public class SpyTest implements FabricClientGameTest {
	private static final List<String> COMMANDS = List.of(
		"tellraw @a \"\\u8ba4 Vous venez de manger une salade de feunuf de +1 XP par action pendant 05:00 ! (/boosters)\"",
		"scoreboard objectives add lg dummy \"TitreBoard\"",
		"scoreboard objectives setdisplay sidebar lg",
		"scoreboard players set LigneBoard lg 7",
		"bossbar add lg:test \"BarreTest\"",
		"bossbar set lg:test players @a",
		"title @a title \"TitreTest\"",
		"title @a actionbar {\"text\":\"ActionTest\",\"font\":\"lg:icones\"}",
		"summon minecraft:text_display ~ ~2 ~1 {text:\"HologrammeTest 47:12\"}",
		"effect give @a minecraft:speed 60 1",
		"give @a minecraft:apple[minecraft:custom_name=\"SaladeTest\",minecraft:item_model=\"minecraft:carrot\"] 2",
		"setblock ~ ~ ~2 minecraft:chest{Items:[{Slot:3b,id:\"minecraft:diamond\",count:5}]}"
	);

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(20);
			for (String command : COMMANDS) world.getServer().runCommand("execute as @p at @s run " + command);
			context.waitTicks(60);
			// Le menu d'un coffre, comme les menus du serveur
			world.getServer().runOnServer(server -> {
				var player = server.getPlayerList().getPlayers().getFirst();
				var pos = player.blockPosition().offset(0, 0, 2);
				player.openMenu((net.minecraft.world.MenuProvider) player.level().getBlockEntity(pos));
			});
			context.waitTicks(40);
			context.takeScreenshot("espion");
			String text = read();
			for (String expected : List.of("CHAT : 认 Vous venez de manger une salade", "TitreBoard", "[7] LigneBoard", "BarreTest",
				"TITRE : TitreTest", "ActionTest", "lg:icones", "minecraft:speed niveau 2", "SaladeTest", "minecraft:item_model",
				"MENU : ", "[3] Diamond",
				"HologrammeTest 47:12", "largeur totale ")) {
				if (!text.contains(expected)) throw new AssertionError("Absent du fichier de l'espion : " + expected + "\n" + text);
			}
			System.out.println("[lghud-test] OK\n" + text);
		}
	}

	private static String read() {
		try (var files = Files.list(LgHud.folder())) {
			Path latest = files.max(Comparator.comparing(Path::getFileName)).orElseThrow();
			return Files.readString(latest);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
}
