package fr.alykell.lghud.test;

import fr.alykell.aloria.hud.AloriaHud;
import fr.alykell.lghud.Boosters;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Mange une fausse salade de feunuf, reçoit les vrais messages de Lostgard, puis ouvre un faux menu /boosters. */
public class BoostersTest implements FabricClientGameTest {
	private static final String SALAD = "minecraft:custom_name=\"Salade de feunuf\",minecraft:item_model=\"minecraft:beetroot_soup\","
		+ "minecraft:custom_data={itemsadder:{namespace:\"myitems\",id:\"feunuf_salad\"}}";
	private static final String LOOT = "minecraft:custom_name=\"Booster de loots • Agriculteur\","
		+ "minecraft:custom_data={itemsadder:{namespace:\"myitems\",id:\"boosterlootagri\"}}";

	private static final String JOB = "minecraft:custom_name=\"Booster d'XP métier • Agriculteur\","
		+ "minecraft:custom_data={itemsadder:{namespace:\"myitems\",id:\"boosteragriculteur\"}}";
	private static final String GLOBAL = "minecraft:custom_name=\"Booster d'XP métier\","
		+ "minecraft:custom_data={itemsadder:{namespace:\"myitems\",id:\"boostermetierfree\"}}";

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.runOnClient(mc -> AloriaHud.modules().stream().filter(m -> m.id().equals("effects"))
				.forEach(m -> AloriaHud.config().get(m).enabled = true));
			run(world, "effect give @s minecraft:speed 100000 1");
			run(world, "give @s minecraft:paper[" + SALAD + ",minecraft:food={nutrition:4,saturation:2.0,can_always_eat:true},minecraft:consumable={consume_seconds:1.0}] 8");
			context.waitTicks(10);

			// Un message sans objet utilisé (booster d'un autre, texte recopié) n'ajoute rien
			run(world, "tellraw @s \"Vous venez de manger une salade de feunuf de +1 XP pendant 05:00 ! (/boosters)\"");
			context.waitTicks(5);
			expect(context, "sans objet");

			context.getInput().holdKeyFor(options -> options.keyUse, 26);
			run(world, "tellraw @s \"\\u8ba4 Vous venez de manger une salade de feunuf de +1 XP par action sur vos objets évolutifs pendant 05:00 ! (/boosters)\"");
			context.waitTicks(5);
			expect(context, "mangée", "Salade de feunuf +1 XP", "300");

			context.getInput().holdKeyFor(options -> options.keyUse, 26);
			run(world, "tellraw @s \"\\u771f Vous avez déjà une salade de feunuf active pendant encore 04:14 ! (/boosters)\"");
			context.waitTicks(5);
			expect(context, "déjà active", "Salade de feunuf +1 XP", "254");

			run(world, "setblock ~ ~ ~2 minecraft:chest{Items:["
				+ item(1, "paper", SALAD, "03:20") + "," + item(2, "honey_bottle", LOOT, "11:56")
				+ "," + item(3, "honey_bottle", JOB, "18:57") + "," + item(4, "honey_bottle", GLOBAL, "15:50") + "]}");
			open(context, world);
			expect(context, "menu", "Salade de feunuf +1 XP", "200", "Booster loots Agriculteur +0.92%", "716", "Booster Agriculteur +14.35%", "1137", "Booster XP global +13.43%", "950");
			context.runOnClient(mc -> mc.player.closeContainer());
			context.waitTicks(10);
			context.takeScreenshot("boosters");

			// Jeu relancé : tout revient, avec le temps qui a continué
			context.runOnClient(mc -> Boosters.restart());
			expect(context, "oublié");
			context.waitTicks(3);
			expect(context, "jeu relancé", "Salade de feunuf +1 XP", "199", "Booster loots Agriculteur +0.92%", "715", "Booster Agriculteur +14.35%", "1136", "Booster XP global +13.43%", "949");

			// Un booster absent du menu est fini
			run(world, "setblock ~ ~ ~2 minecraft:chest{Items:[" + item(2, "honey_bottle", LOOT, "00:03") + "]} replace");
			run(world, "data modify block ~ ~ ~2 Items set value [" + item(2, "honey_bottle", LOOT, "00:03") + "]");
			open(context, world);
			expect(context, "salade finie", "Booster loots Agriculteur +0.92%", "3");
			context.runOnClient(mc -> mc.player.closeContainer());
			context.waitTicks(80);
			expect(context, "tout fini");
			System.out.println("[lghud-test] boosters OK");
		}
	}

	private static String item(int slot, String id, String components, String left) {
		String map = components.replaceAll("(minecraft:\\w+)=", "\"$1\":");
		String bonus = components == SALAD ? "+1 XP par action" : components == LOOT ? "+0.92%" : components == JOB ? "+14.35%" : "+13.43%";
		return "{Slot:" + slot + "b,id:\"minecraft:" + id + "\",count:1,components:{" + map
			+ ",\"minecraft:lore\":[\"Bonus : " + bonus + "\",\"Temps restant : " + left + "\"]}}";
	}

	private static void run(TestSingleplayerContext world, String command) {
		world.getServer().runCommand("execute as @p at @s run " + command);
	}

	private static void open(ClientGameTestContext context, TestSingleplayerContext world) {
		context.waitTicks(3);
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			player.openMenu((net.minecraft.world.MenuProvider) player.level().getBlockEntity(player.blockPosition().offset(0, 0, 2)));
		});
		context.waitTicks(10);
	}

	/** Paires nom, secondes restantes (à 4 s près) */
	private static void expect(ClientGameTestContext context, String step, String... expected) {
		var active = context.computeOnClient(mc -> Boosters.active());
		boolean ok = active.size() == expected.length / 2;
		for (int i = 0; ok && i < active.size(); i++) {
			int left = Integer.parseInt(expected[i * 2 + 1]);
			ok = (active.get(i).name() + " " + active.get(i).detail()).equals(expected[i * 2]) && active.get(i).seconds() <= left && active.get(i).seconds() >= left - 4;
		}
		if (!ok) throw new AssertionError("Étape « " + step + " » : " + active);
	}
}
