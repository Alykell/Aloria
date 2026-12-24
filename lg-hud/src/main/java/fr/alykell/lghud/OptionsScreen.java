package fr.alykell.lghud;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Sous-menu LG-HUD de /options : même fond et mêmes boutons que le sous-menu « Affichage » de Lostgard.
 * Tout se passe dans le jeu : le bouton ajouté au menu du serveur et les clics d'ici ne lui sont jamais envoyés.
 */
public final class OptionsScreen extends ContainerScreen {
	/** Fond du sous-menu « Affichage » (image du pack, dans le titre du menu) */
	private static final Component TITLE = Component.literal("\uf80a\uf809").append(Component.literal("\ue0ef").withStyle(ChatFormatting.WHITE));
	private static final int BACK = 0;
	private static final int CLOSE = 8;
	private static final int SOUND = 23;
	private static final String BUTTON = "LG-HUD";
	/** Logo de Lostgard, comme dans /menu */
	private static final String BUTTON_ICON = "iconlogo";
	private static final int TITLE_COLOR = 0x7DFFBE;
	private static final int TEXT_COLOR = 0xDBDBDB;

	private record Choice(int slot, String name, String text, Predicate<Options> on, Consumer<Options> toggle) {
	}

	private static final List<Choice> CHOICES = List.of(
		new Choice(2, "Boosters", "vos boosters dans le module Effets d'Aloria HUD", o -> o.boosters, o -> o.boosters = !o.boosters),
		new Choice(3, "Oeuf en éclosion", "l'oeuf de votre inkubatar en haut de votre écran", o -> o.egg, o -> o.egg = !o.egg),
		new Choice(4, "Expéditions", "vos expéditions en haut de votre écran", o -> o.trips, o -> o.trips = !o.trips),
		new Choice(5, "Niniche", "vos familiers au repos en haut de votre écran", o -> o.kennel, o -> o.kennel = !o.kennel),
		new Choice(11, "Temps du dernier retour", null, o -> o.lastTrip, o -> o.lastTrip = !o.lastTrip),
		new Choice(12, "Scoreboard des familiers", "vos familiers dans le scoreboard de Lostgard", o -> PetsPanel.shown(), o -> PetsPanel.toggle()),
		new Choice(20, "Message : expéditions", "un gros message quand une expédition est rentrée", o -> o.tripAlert, o -> o.tripAlert = !o.tripAlert),
		new Choice(21, "Message : niniche", "un gros message quand un familier est reposé", o -> o.kennelAlert, o -> o.kennelAlert = !o.kennelAlert),
		new Choice(22, "Message : inkubatar", "un gros message quand votre oeuf est prêt à éclore", o -> o.eggAlert, o -> o.eggAlert = !o.eggAlert),
		new Choice(SOUND, "Son des messages", null, o -> o.alertSound, o -> o.alertSound = !o.alertSound)
	);

	private final Screen parent;
	private final SimpleContainer container;

	private OptionsScreen(Screen parent, Inventory inventory, SimpleContainer container) {
		super(ChestMenu.threeRows(0, inventory, container), inventory, TITLE);
		this.parent = parent;
		this.container = container;
		fill();
	}

	/** Ajoute le bouton LG-HUD au-dessus d'« Affichage » dans le menu /options affiché (la case doit être vide) */
	static void tick(Minecraft mc) {
		if (!LgHud.onLostgard() || !(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || screen instanceof OptionsScreen) return;
		List<Slot> slots = screen.getMenu().slots;
		for (int i = 9; i < slots.size(); i++) {
			Slot slot = slots.get(i);
			if (slot.container instanceof Inventory) return;
			if (!slot.hasItem() || !"myitems:screen".equals(Boosters.itemId(slot.getItem())) || !slot.getItem().getHoverName().getString().equals("Affichage")) continue;
			Slot above = slots.get(i - 9);
			if (!above.hasItem()) above.set(named(PackItems.button(BUTTON_ICON), Component.literal(BUTTON).withStyle(s -> s.withColor(TITLE_COLOR).withBold(true)), List.of(
				Component.empty(), text("Choisissez ce que le mod LG-HUD affiche :"), text("boosters, oeuf, expéditions, niniche."))));
			return;
		}
	}

	/** Clic sur le bouton ajouté : ouvre le sous-menu au lieu de prévenir le serveur, qui ne connaît pas cet objet */
	public static boolean clicked(AbstractContainerScreen<?> screen, Slot slot) {
		if (screen instanceof OptionsScreen || slot == null || slot.container instanceof Inventory || !slot.hasItem() || !LgHud.onLostgard()) return false;
		if (!("myitems:" + BUTTON_ICON).equals(Boosters.itemId(slot.getItem())) || !slot.getItem().getHoverName().getString().equals(BUTTON)) return false;
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(new OptionsScreen(screen, mc.player.getInventory(), new SimpleContainer(27)));
		return true;
	}

	private void fill() {
		Options options = Options.get();
		container.setItem(BACK, named(PackItems.button("left_back"), Component.literal("Retourner au précédent menu").withStyle(s -> s.withColor(0xFF8C00)), List.of()));
		container.setItem(CLOSE, named(PackItems.button("red_cross"), Component.literal("Fermer le menu").withStyle(s -> s.withColor(0xFF0011)), List.of()));
		for (Choice choice : CHOICES) {
			boolean on = choice.on().test(options);
			List<Component> lore = new ArrayList<>();
			lore.add(Component.empty());
			if (choice.slot() == SOUND) {
				lore.add(text(on ? "Un son accompagne les messages." : "Les messages s'affichent sans son."));
				lore.add(text(on ? "Cliquez pour le couper." : "Cliquez pour l'activer."));
			} else if (choice.text() == null) {
				lore.add(text(on ? "Affiche le temps de la dernière expédition à rentrer." : "Affiche le temps de la prochaine expédition à rentrer."));
				lore.add(text(on ? "Cliquez pour voir plutôt la prochaine." : "Cliquez pour voir plutôt la dernière."));
			} else {
				lore.add(Component.literal("En cliquant, vous ").withStyle(ChatFormatting.GRAY)
					.append(on ? Component.literal("n'afficherez plus").withStyle(ChatFormatting.RED) : Component.literal("afficherez").withStyle(ChatFormatting.GREEN)));
				lore.add(Component.literal(choice.text() + ".").withStyle(ChatFormatting.GRAY));
			}
			container.setItem(choice.slot(), named(PackItems.button(on ? "green_button" : "red_button"),
				Component.literal(choice.name()).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD), lore));
		}
	}

	private static Component text(String text) {
		return Component.literal(text).withStyle(s -> s.withColor(TEXT_COLOR));
	}

	private static ItemStack named(ItemStack stack, Component name, List<Component> lore) {
		stack.set(DataComponents.CUSTOM_NAME, Component.empty().withStyle(s -> s.withItalic(false)).append(name));
		stack.set(DataComponents.LORE, new ItemLore(lore.stream().map(line -> (Component) Component.empty().withStyle(s -> s.withItalic(false)).append(line)).toList()));
		return stack;
	}

	@Override
	protected void slotClicked(Slot slot, int slotId, int button, ContainerInput input) {
		// Jamais transmis au serveur : il a toujours /options ouvert et prendrait le clic pour une case de ce menu
		if (slot == null || slot.container != container || input != ContainerInput.PICKUP) return;
		if (slot.index == BACK) {
			minecraft.gui.setScreen(parent);
		} else if (slot.index == CLOSE) {
			onClose();
		} else {
			for (Choice choice : CHOICES) {
				if (choice.slot() != slot.index) continue;
				choice.toggle().accept(Options.get());
				Options.get().save();
				fill();
			}
		}
	}
}
