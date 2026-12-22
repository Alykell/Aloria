package fr.alykell.lghud.test;

import com.mojang.blaze3d.platform.InputConstants;
import fr.alykell.lghud.Options;
import fr.alykell.lghud.OptionsScreen;
import fr.alykell.lghud.Pets;
import fr.alykell.lghud.TopBar;
import fr.alykell.lghud.mixin.BossOverlayAccessor;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Expéditions et niniche dans la barre du haut, puis sous-menu LG-HUD de /options (vrais clics). */
public class PetsTest implements FabricClientGameTest {
	private static final String YELLOW = "fff176";
	private static final String ORANGE = "ffae57";
	private static final String RED = "ff7070";
	private static final String GREEN = "b6f09c";

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(20);
			context.runOnClient(mc -> Pets.restart());
			String player = context.computeOnClient(mc -> mc.player.getGameProfile().name());
			EggTest.run(world, "bossbar add lg:hud \"\"");
			EggTest.run(world, "bossbar set lg:hud players @a");
			EggTest.bar(context, world, EggTest.LONG);
			expect(context, "rien");

			chat(context, world, "\\u26a0 Joueur \\u2022 Vos familiers Griffor et Gemmosaure partent ensemble en expédition vers Toundra glaciale (8h) !");
			expect(context, "faux message");
			chat(context, world, "\\u8ba4 Vos familiers Griffor et Gemmosaure partent ensemble en expédition vers Toundra glaciale (2h) !");
			expect(context, "1 expédition", "2h00min " + YELLOW);
			chat(context, world, "\\u8ba4 Vos familiers Griffor et Minhoue partent ensemble en expédition vers Forêt ancestrale (8h) !");
			expect(context, "2 expéditions", "8h00min " + ORANGE);
			chat(context, world, "\\u8ba4 Vos familiers Griffor et Solaroi partent ensemble en expédition vers Volcan ardent (4h) !");
			expect(context, "3 expéditions", "8h00min " + RED);
			context.runOnClient(mc -> Options.get().lastTrip = false);
			expect(context, "prochain retour", "2h00min " + RED);
			context.runOnClient(mc -> Options.get().lastTrip = true);

			// Le texte flottant donne le premier retour : les autres ne bougent pas
			context.waitTicks(110);
			EggTest.run(world, "summon minecraft:text_display ~ ~2 ~1 {Tags:[\"exp\"],text:\"Expéditions de " + player + "\\n3 en cours • retour dans 1h 30m\"}");
			EggTest.run(world, "summon minecraft:text_display ~1 ~2 ~1 {text:\"Expéditions de UnAutre\\n1 en cours • retour dans 10m 02s\"}");
			context.waitTicks(30);
			expect(context, "texte flottant", "8h00min " + RED);
			context.runOnClient(mc -> Options.get().lastTrip = false);
			expect(context, "premier retour recalé", "1h30min " + RED);
			context.runOnClient(mc -> Options.get().lastTrip = true);
			display(world, "exp", "Expéditions de " + player + "\\n2 en cours • retour dans 3h 59m");
			context.waitTicks(30);
			expect(context, "une de moins", "8h00min " + ORANGE);

			EggTest.run(world, "summon minecraft:text_display ~-1 ~2 ~1 {Tags:[\"nin\"],text:\"Niniche de " + player + "\\n3 au repos • 1h 44m\"}");
			context.waitTicks(30);
			expect(context, "niniche", "8h00min " + ORANGE, "1h44min " + RED);
			context.takeScreenshot("familiers-barre");
			EggTest.run(world, "kill @e[tag=nin]");
			context.waitTicks(60);
			chat(context, world, "\\u8ba4 Le repos de 3 familier(s) est maintenant 2x plus rapide !");
			expect(context, "niniche accélérée", "8h00min " + ORANGE, "52min " + RED);
			context.runOnClient(mc -> Pets.restart());
			context.waitTicks(3);
			expect(context, "jeu relancé", "8h00min " + ORANGE, "52min " + RED);

			options(context, world);

			for (int i = 0; i < 3; i++) chat(context, world, "\\u8ba4 Votre familier est réveillé avec 100 points d'énergie !");
			expect(context, "réveillés", "8h00min " + ORANGE);
			chat(context, world, "\\u8ba4 Vous avez récupéré la récolte de Griffor ! Votre familier revient dans votre inventaire.");
			expect(context, "récolte", "8h00min " + YELLOW);
			display(world, "exp", "Expéditions de " + player + "\\n1 en cours • retour dans 2s");
			context.waitTicks(130);
			display(world, "exp", "Récolte prête !\\nExpéditions de " + player);
			context.waitTicks(60);
			// Les fonds du test n'ont pas de « P » : repli sur 0min
			expect(context, "prête", "0min " + GREEN);
			chat(context, world, "\\u8ba4 Vous avez récupéré la récolte de Griffor ! Votre familier revient dans votre inventaire.");
			expect(context, "tout récupéré");
			System.out.println("[lghud-test] familiers OK");
		}
	}

	private static void options(ClientGameTestContext context, TestSingleplayerContext world) {
		EggTest.run(world, "setblock ~ ~ ~2 minecraft:air");
		EggTest.run(world, "setblock ~ ~ ~2 minecraft:chest{Items:[{Slot:13b,id:\"minecraft:paper\",count:1,components:{\"minecraft:custom_name\":\"Affichage\","
			+ "\"minecraft:item_model\":\"minecraft:painting\",\"minecraft:custom_data\":{itemsadder:{namespace:\"myitems\",id:\"screen\"}}}}]}");
		context.waitTicks(3);
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			player.openMenu((net.minecraft.world.MenuProvider) player.level().getBlockEntity(player.blockPosition().offset(0, 0, 2)));
		});
		context.waitTicks(10);
		check(context, "bouton absent de /options", mc -> menu(mc).getMenu().slots.get(4).getItem().getHoverName().getString().equals("LG-HUD"));
		click(context, 4);
		check(context, "sous-menu pas ouvert", mc -> mc.gui.screen() instanceof OptionsScreen);
		context.takeScreenshot("options-lghud");
		click(context, 4);
		check(context, "expéditions pas coupées", mc -> !Options.get().trips);
		expect(context, "expéditions coupées", "52min " + RED);
		click(context, 5);
		expect(context, "tout coupé");
		click(context, 4);
		click(context, 5);
		expect(context, "tout remis", "8h00min " + ORANGE, "52min " + RED);
		click(context, 0);
		check(context, "retour à /options", mc -> mc.gui.screen() != null && !(mc.gui.screen() instanceof OptionsScreen));
		world.getServer().runOnServer(server -> {
			var menu = server.getPlayerList().getPlayers().getFirst().containerMenu;
			if (!menu.getCarried().isEmpty() || menu.slots.get(4).hasItem() || !menu.slots.get(13).hasItem()) throw new AssertionError("Un clic est parti au serveur");
		});
		click(context, 4);
		click(context, 8);
		check(context, "menu pas fermé", mc -> mc.gui.screen() == null && mc.player.containerMenu == mc.player.inventoryMenu);
		context.waitTicks(3);
		world.getServer().runOnServer(server -> {
			var player = server.getPlayerList().getPlayers().getFirst();
			if (player.containerMenu != player.inventoryMenu) throw new AssertionError("Menu resté ouvert côté serveur");
		});
	}

	private static AbstractContainerScreen<?> menu(net.minecraft.client.Minecraft mc) {
		return (AbstractContainerScreen<?>) mc.gui.screen();
	}

	private static void click(ClientGameTestContext context, int index) {
		double[] at = context.computeOnClient(mc -> {
			var slot = menu(mc).getMenu().slots.get(index);
			double scale = mc.getWindow().getGuiScale();
			return new double[]{((mc.gui.screen().width - 176) / 2 + slot.x + 8) * scale, ((mc.gui.screen().height - 168) / 2 + slot.y + 8) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(8);
	}

	private static void check(ClientGameTestContext context, String problem, java.util.function.Predicate<net.minecraft.client.Minecraft> ok) {
		if (!context.computeOnClient(ok::test)) throw new AssertionError(problem);
	}

	private static void display(TestSingleplayerContext world, String tag, String text) {
		EggTest.run(world, "execute as @e[tag=" + tag + "] run data merge entity @s {text:\"" + text + "\"}");
	}

	private static void chat(ClientGameTestContext context, TestSingleplayerContext world, String text) {
		EggTest.run(world, "tellraw @s \"" + text + "\"");
		context.waitTicks(5);
	}

	/** Temps et couleur de chaque case ajoutée, dans l'ordre ; largeur totale nulle ; icônes à leur place, de gauche à droite */
	private static void expect(ClientGameTestContext context, String step, String... cells) {
		String problem = context.computeOnClient(mc -> {
			Component name = ((BossOverlayAccessor) mc.gui.hud.getBossOverlay()).lghud$events().values().iterator().next().getName();
			Component shown = TopBar.decorate(name);
			if (cells.length == 0) return shown == name ? null : "barre modifiée : " + shown.getString().replaceAll("[^ -~]", "?");
			List<String> found = new ArrayList<>();
			shown.visit((style, text) -> {
				if (style.getFont().toString().contains("/texte") && text.startsWith("\ue2f3") && style.getColor() != null)
					found.add(text.substring(1, text.indexOf('\ue2f1')) + " " + String.format("%06x", style.getColor().getValue()));
				return Optional.empty();
			}, net.minecraft.network.chat.Style.EMPTY);
			if (!found.equals(List.of(cells))) return "attendu " + List.of(cells) + ", affiché " + found;
			if (mc.font.width(shown) != 0) return "largeur " + mc.font.width(shown);
			List<TopBar.Place> places = TopBar.places();
			if (places.size() != cells.length) return "places " + places;
			float before = 0;
			for (TopBar.Place place : places) {
				if (place == null || place.x() <= before || place.y() != 1 || place.width() != 12) return "places " + places;
				before = place.x();
			}
			return null;
		});
		if (problem != null) throw new AssertionError("Étape « " + step + " » : " + problem);
	}
}
