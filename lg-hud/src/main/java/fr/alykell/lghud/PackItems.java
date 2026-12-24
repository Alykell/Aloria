package fr.alykell.lghud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Objets du pack de Lostgard dont on réutilise la texture. Les numéros de texture peuvent changer quand le pack est mis à jour :
 * l'objet vu en jeu passe avant le numéro relevé avec l'espion.
 */
final class PackItems {
	/** Numéros relevés le 2026-12-22 */
	private static final Map<String, Integer> MODELS = Map.of("green_button", 10755, "red_button", 10754, "left_back", 10360, "red_cross", 10353,
		"iconlogo", 10419, "confiture_magique", 11016);
	/** Icônes des familiers : « griffor_sprite_epic », quatre numéros de suite par espèce, dans cet ordre */
	private static final List<String> PETS = List.of("minhoue", "golemort", "griffor", "krakyss", "enchanchouette", "gemmosaure", "solaroi", "fantomou");
	private static final List<String> RARITIES = List.of("common", "rare", "epic", "legendary");
	private static final int FIRST_PET = 11124;
	/** Dernière icône vue de chaque espèce, dans un menu ou l'inventaire : la rareté n'est pas dans les messages du chat */
	private static final Map<String, String> PET_SEEN = new HashMap<>();
	private static final String SHINY = "poudre_shiny";
	private static final Map<String, ItemStack> SEEN = new HashMap<>();
	private static int ticks;

	private PackItems() {
	}

	static ItemStack button(String id) {
		ItemStack seen = SEEN.get(id);
		if (seen != null) return seen.copy();
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) model(id)), List.of(), List.of(), List.of()));
		CompoundTag item = new CompoundTag();
		item.putString("namespace", "myitems");
		item.putString("id", id);
		CompoundTag data = new CompoundTag();
		data.put("itemsadder", item);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		return stack;
	}

	private static int model(String id) {
		Integer model = MODELS.get(id);
		if (model != null) return model;
		String[] parts = id.split("_sprite_");
		return FIRST_PET + PETS.indexOf(parts[0]) * RARITIES.size() + RARITIES.indexOf(parts[1]);
	}

	/** Texture d'un familier dont on connaît le numéro */
	static boolean isPet(String id) {
		String[] parts = id.split("_sprite_");
		return parts.length == 2 && PETS.contains(parts[0]) && RARITIES.contains(parts[1]);
	}

	/** Icône d'un familier d'après son nom (« Griffor »), vide si l'espèce est inconnue */
	static String pet(String name) {
		String species = name.strip().toLowerCase(Locale.ROOT);
		if (!PETS.contains(species)) return "";
		return PET_SEEN.getOrDefault(species, species + "_sprite_rare");
	}

	static ItemStack jam() {
		return button("confiture_magique");
	}

	/** Son numéro de texture n'a pas été relevé : l'objet vu en jeu, sinon de la poudre lumineuse */
	static ItemStack shiny() {
		ItemStack seen = SEEN.get(SHINY);
		return seen != null ? seen.copy() : new ItemStack(Items.GLOWSTONE_DUST);
	}

	/** « poudre shiny » posée dans l'inkubatar ou dans l'inventaire (la case vide du menu porte le même nom, sur l'objet « vide ») */
	static boolean isShiny(ItemStack stack, String id) {
		return !id.endsWith(":vide") && stack.getHoverName().getString().strip().equalsIgnoreCase("poudre shiny");
	}

	static ItemStack trips() {
		return new ItemStack(Items.COMPASS);
	}

	/** Un Griffor, le familier le plus souvent au repos */
	static ItemStack kennel() {
		return button("griffor_sprite_rare");
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || !LgHud.onLostgard() || ++ticks % 10 != 0) return;
		List<Slot> slots = mc.gui.screen() instanceof AbstractContainerScreen<?> screen ? screen.getMenu().slots : mc.player.inventoryMenu.slots;
		for (Slot slot : slots) {
			ItemStack stack = slot.getItem();
			String id = stack.isEmpty() ? null : Boosters.itemId(stack);
			if (id == null) continue;
			String key = id.substring(id.indexOf(':') + 1);
			if (isPet(key)) PET_SEEN.put(key.substring(0, key.indexOf('_')), key);
			if (isShiny(stack, id)) SEEN.putIfAbsent(SHINY, stack.copyWithCount(1));
			if (MODELS.containsKey(key) || isPet(key)) SEEN.putIfAbsent(key, stack.copyWithCount(1));
		}
	}
}
