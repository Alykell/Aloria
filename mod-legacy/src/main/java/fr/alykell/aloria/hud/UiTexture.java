package fr.alykell.aloria.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.client.texture.TextureUtil;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Image du mod (formes lisses, plage floutée) lue dans le jar : sans Fabric API, la 1.8.9 ne voit pas les ressources
 * des mods. Filtrage doux et bords bloqués, comme le .mcmeta du mod moderne.
 */
public final class UiTexture extends AbstractTexture {
	private final String path;

	private UiTexture(String path) {
		this.path = path;
	}

	/** Charge l'image la première fois qu'on la dessine */
	public static void ensure(Identifier id) {
		if (!AloriaHud.MOD_ID.equals(id.getNamespace())) return;
		TextureManager manager = MinecraftClient.getInstance().getTextureManager();
		if (manager.getTexture(id) == null) manager.loadTexture(id, new UiTexture("/assets/" + id.getNamespace() + "/" + id.getPath()));
	}

	@Override
	public void load(ResourceManager manager) throws IOException {
		try (InputStream in = UiTexture.class.getResourceAsStream(path)) {
			if (in == null) throw new FileNotFoundException(path);
			BufferedImage image = ImageIO.read(in);
			clearGlId();
			TextureUtil.method_5860(getGlId(), image, true, true);
		}
	}
}
