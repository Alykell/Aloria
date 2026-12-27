package fr.alykell.lghud.test;

import fr.alykell.lghud.AloriaLink;
import fr.alykell.lghud.BoosterHud;
import fr.alykell.lghud.BoosterScreen;
import fr.alykell.lghud.Boosters;
import fr.alykell.lghud.Options;
import com.mojang.blaze3d.platform.InputConstants;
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
			boolean aloria = System.getenv("LGHUD_ALORIA") != null;
			check(context, "Aloria HUD", mc -> AloriaLink.active() == aloria);
			if (aloria) context.runOnClient(mc -> Aloria.showEffects());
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
			if (!aloria) place(context);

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
			System.out.println("[lghud-test] boosters OK" + (aloria ? " (avec Aloria HUD)" : ""));
		}
	}

	/** /lghud, glisser en bas à droite, molette, boutons (vraie souris) ; le réglage est relu du fichier */
	private static void place(ClientGameTestContext context) {
		context.runOnClient(mc -> mc.player.connection.sendCommand("lghud"));
		context.waitTicks(3);
		check(context, "/lghud", mc -> mc.gui.screen() instanceof BoosterScreen);
		context.takeScreenshot("boosters-placement");
		var before = context.computeOnClient(BoostersTest::bounds);
		move(context, before.x() + 10, before.y() + 10);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		int[] screen = context.computeOnClient(mc -> new int[] {mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()});
		move(context, screen[0] - 20, 30);
		context.waitTick();
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		var after = context.computeOnClient(BoostersTest::bounds);
		if (after.x() + after.width() != screen[0] - 3 || Math.abs(after.y() - 20) > 1 || !Options.get().boosterAnchor.equals("tr")) throw new AssertionError("Glissé : " + before + " → " + after);
		move(context, after.x() + 10, after.y() + 10);
		context.getInput().scroll(1);
		context.waitTick();
		check(context, "molette", mc -> Options.get().boosterScale == 1.1f && bounds(mc).x() + bounds(mc).width() == screen[0] - 3);
		context.clickScreenButton("Fond : oui");
		context.waitTick();
		check(context, "fond", mc -> !Options.get().boosterBackground);
		context.clickScreenButton("Police : Aloria");
		context.clickScreenButton("Couleur");
		context.waitTick();
		context.takeScreenshot("boosters-places");
		context.clickScreenButton("Terminé");
		context.waitTicks(2);
		check(context, "fermé et enregistré", mc -> {
			try {
				return mc.gui.screen() == null && java.nio.file.Files.readString(fr.alykell.lghud.LgHud.folder().resolve("options.json")).contains("\"boosterAnchor\": \"tr\"");
			} catch (java.io.IOException e) {
				return false;
			}
		});
	}

	/** À part : chargée seulement avec Aloria HUD */
	private static final class Aloria {
		static void showEffects() {
			var hud = fr.alykell.aloria.hud.AloriaHud.config();
			fr.alykell.aloria.hud.AloriaHud.modules().stream().filter(m -> m.id().equals("effects")).forEach(m -> hud.get(m).enabled = true);
		}
	}

	private static BoosterHud.Bounds bounds(net.minecraft.client.Minecraft mc) {
		return BoosterHud.bounds(Boosters.active(), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
	}

	private static void move(ClientGameTestContext context, int x, int y) {
		int scale = context.computeOnClient(mc -> (int) mc.getWindow().getGuiScale());
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTick();
	}

	private static void check(ClientGameTestContext context, String step, java.util.function.Predicate<net.minecraft.client.Minecraft> ok) {
		if (!context.computeOnClient(ok::test)) throw new AssertionError("Étape « " + step + " »");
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
