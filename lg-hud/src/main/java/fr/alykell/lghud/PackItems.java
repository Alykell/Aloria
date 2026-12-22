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
import java.util.Map;

/**
 * Objets du pack de Lostgard dont on réutilise la texture. Les numéros de texture peuvent changer quand le pack est mis à jour :
 * l'objet vu en jeu passe avant le numéro relevé avec l'espion.
 */
final class PackItems {
	/** Numéros relevés le 2026-12-22 */
	private static final Map<String, Integer> MODELS = Map.of("green_button", 10755, "red_button", 10754, "left_back", 10360, "red_cross", 10353,
		"iconlogo", 10419, "griffor_sprite_rare", 11133);
	private static final Map<String, ItemStack> SEEN = new HashMap<>();
	private static int ticks;

	private PackItems() {
	}

	static ItemStack button(String id) {
		ItemStack seen = SEEN.get(id);
		if (seen != null) return seen.copy();
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) MODELS.get(id)), List.of(), List.of(), List.of()));
		CompoundTag item = new CompoundTag();
		item.putString("namespace", "myitems");
		item.putString("id", id);
		CompoundTag data = new CompoundTag();
		data.put("itemsadder", item);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		return stack;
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
			if (MODELS.containsKey(key)) SEEN.putIfAbsent(key, stack.copyWithCount(1));
		}
	}
}
