package fr.alykell.lghud.mixin;

import fr.alykell.lghud.OptionsScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bouton LG-HUD ajouté au menu /options. */
@Mixin(AbstractContainerScreen.class)
public class ContainerScreenMixin {
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
	private void lghud$openOptions(Slot slot, int slotId, int button, ContainerInput input, CallbackInfo ci) {
		if (OptionsScreen.clicked((AbstractContainerScreen<?>) (Object) this, slot)) ci.cancel();
	}
}
