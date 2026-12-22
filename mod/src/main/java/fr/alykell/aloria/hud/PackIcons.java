package fr.alykell.aloria.hud;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipFile;

/**
 * Images de la page « Packs de ressources ». Packs Modrinth : leur propre image (pack.png du zip téléchargé, sinon une
 * copie dans le mod ou l'icône du projet sur Modrinth). Packs d'Aloria : composées des textures du jeu, barrées par
 * le bloc barrière (feu à plat, cube de pierre, cristal de l'End).
 */
public final class PackIcons {
	private static Identifier vanilla(String path) {
		return Identifier.fromNamespaceAndPath("minecraft", "textures/" + path + ".png");
	}

	private static final Identifier FIRE = vanilla("block/fire_0");
	private static final Identifier BARRIER = vanilla("item/barrier");
	private static final Identifier STONE = vanilla("block/stone");
	private static final Identifier CRYSTAL = vanilla("entity/end_crystal/end_crystal");
	/** Côté des images d'origine une fois réduites (interface 4 : 24 × 4 pixels) */
	private static final int ICON_PX = 96;
	/** Images d'origine prêtes (null : introuvable), et celles en cours de chargement */
	private static final Map<String, @Nullable Identifier> ORIGINALS = new HashMap<>();
	/** Copies dans le mod (licence permettant de les redistribuer, voir licenses/) */
	private static final Map<String, String> BUNDLED = Map.of("redstone", "/assets/aloriahud/textures/ui/packs/redstone.png");
	private static final Map<String, String> ICON_URLS = Map.of("enchantIcons",
		"https://cdn.modrinth.com/data/6vhHOIKw/0e65c5452472a00c5bb4c3b0d00d64d0e977e41a.gif");

	private PackIcons() {
	}

	/** Dessine l'image du pack dans un carré ; false si elle n'est pas (encore) disponible */
	public static boolean draw(GuiGraphicsExtractor g, ModrinthPack pack, int x, int y, int size) {
		switch (pack.id) {
			case "lowFire" -> {
				// Première image de l'animation du feu (bande verticale de 32 images)
				flat(g, FIRE, x, y, size, 0, 0, 1, 1 / 32f);
				barrier(g, x, y, size);
			}
			case "noRotation" -> {
				cube(g, STONE, 1, 1, x + size / 2f, y + 1, size * 0.48f, size * 0.48f,
					new float[] {0, 0, 1, 1}, new float[] {0, 0, 1, 1}, new float[] {0, 0, 1, 1});
				barrier(g, x, y, size);
			}
			case "noExplosion" -> {
				crystal(g, x, y, size);
				barrier(g, x, y, size);
			}
			default -> {
				Identifier original = original(pack);
				if (original == null) return false;
				flat(g, original, x, y, size, 0, 0, 1, 1);
			}
		}
		return true;
	}

	private static void barrier(GuiGraphicsExtractor g, int x, int y, int size) {
		Gfx.above(g, 1, () -> flat(g, BARRIER, x + size * 0.15f, y + size * 0.15f, size * 0.7f, 0, 0, 1, 1));
	}

	private static void flat(GuiGraphicsExtractor g, Identifier texture, float x, float y, float size, float u0, float v0, float u1, float v1) {
		int c = Gfx.fade(0xFFFFFFFF);
		Gfx.texture(g, texture, new float[] {x, y, x + size, y + size, u0, v0, u1, v1}, new int[] {c, c, c, c});
	}

	/** Cristal de l'End vu de biais : socle de bedrock, cube intérieur, verre par-dessus (texture 64 × 32) */
	private static void crystal(GuiGraphicsExtractor g, int x, int y, int size) {
		float k = size / 24f;
		float cx = x + size / 2f;
		// Socle 12 × 4 × 12 en (0, 16)
		cube(g, CRYSTAL, 64, 32, cx, y + 13.5f * k, 10.5f * k, 3 * k, new float[] {12, 16, 24, 28}, new float[] {12, 28, 24, 32}, new float[] {24, 28, 36, 32});
		// Cube 8 × 8 × 8 en (32, 0), puis le verre en (0, 0)
		cube(g, CRYSTAL, 64, 32, cx, y + 3.5f * k, 4.5f * k, 4.5f * k, new float[] {40, 0, 48, 8}, new float[] {40, 8, 48, 16}, new float[] {48, 8, 56, 16});
		cube(g, CRYSTAL, 64, 32, cx, y + 0.5f * k, 7 * k, 7 * k, new float[] {8, 0, 16, 8}, new float[] {8, 8, 16, 16}, new float[] {16, 8, 24, 16});
	}

	/**
	 * Pavé vu de biais (dessus, face gauche, face droite) : sommet du dessus en (cx, top), côté a, hauteur h.
	 * Faces : {u0, v0, u1, v1} en pixels d'une texture de texW × texH.
	 */
	private static void cube(GuiGraphicsExtractor g, Identifier texture, float texW, float texH, float cx, float top, float a, float h,
		float[] up, float[] left, float[] right) {
		float dx = a * 0.866f;
		float dy = a / 2f;
		float[] t = {cx, top};
		float[] l = {cx - dx, top + dy};
		float[] r = {cx + dx, top + dy};
		float[] b = {cx, top + 2 * dy};
		float[] quads = new float[48];
		int[] colors = new int[12];
		face(quads, colors, 0, l, b, r, t, up, texW, texH, 0xFFFFFFFF);
		face(quads, colors, 1, l, new float[] {l[0], l[1] + h}, new float[] {b[0], b[1] + h}, b, left, texW, texH, 0xFFC8C8C8);
		face(quads, colors, 2, b, new float[] {b[0], b[1] + h}, new float[] {r[0], r[1] + h}, r, right, texW, texH, 0xFF9A9A9A);
		Gfx.polygons(g, texture, quads, colors);
	}

	/** Coins haut gauche, bas gauche, bas droite, haut droite de la texture */
	private static void face(float[] quads, int[] colors, int n, float[] tl, float[] bl, float[] br, float[] tr, float[] uv,
		float texW, float texH, int shade) {
		float[][] corners = {tl, bl, br, tr};
		float[][] uvs = {{uv[0], uv[1]}, {uv[0], uv[3]}, {uv[2], uv[3]}, {uv[2], uv[1]}};
		int c = Gfx.fade(shade);
		for (int k = 0; k < 4; k++) {
			int i = (n * 4 + k) * 4;
			quads[i] = corners[k][0];
			quads[i + 1] = corners[k][1];
			quads[i + 2] = uvs[k][0] / texW;
			quads[i + 3] = uvs[k][1] / texH;
			colors[n * 4 + k] = c;
		}
	}

	// ---------------------------------------------------------------- images d'origine des packs Modrinth

	private static @Nullable Identifier original(ModrinthPack pack) {
		if (ORIGINALS.containsKey(pack.id)) return ORIGINALS.get(pack.id);
		ORIGINALS.put(pack.id, null);
		Minecraft mc = Minecraft.getInstance();
		CompletableFuture.supplyAsync(() -> load(pack)).thenAcceptAsync(png -> {
			if (png == null) return;
			try (NativeImage source = NativeImage.read(png)) {
				// Réduite en douceur (le jeu l'affiche sans filtrage)
				NativeImage image = new NativeImage(ICON_PX, ICON_PX, false);
				source.resizeSubRectTo(0, 0, source.getWidth(), source.getHeight(), image);
				Identifier id = Identifier.fromNamespaceAndPath(AloriaHud.MOD_ID, "pack_icon/" + pack.id.toLowerCase(java.util.Locale.ROOT));
				//#if MC >= 12105
				mc.getTextureManager().register(id, new DynamicTexture(() -> "Aloria pack icon " + pack.id, image));
				//#else
				//$$ mc.getTextureManager().register(id, new DynamicTexture(image));
				//#endif
				ORIGINALS.put(pack.id, id);
			} catch (Throwable e) {
				AloriaHud.LOGGER.warn("Image du pack {} illisible", pack.id, e);
			}
		}, mc).exceptionally(e -> {
			AloriaHud.LOGGER.warn("Image du pack {} introuvable", pack.id, e);
			return null;
		});
		return null;
	}

	/** Image d'origine, réduite et en PNG ; null si introuvable (hors du fil du jeu) */
	private static byte @Nullable [] load(ModrinthPack pack) {
		byte[] raw = null;
		Path zip = pack.zip();
		if (zip != null) {
			try (ZipFile file = new ZipFile(zip.toFile())) {
				var entry = file.getEntry("pack.png");
				if (entry != null) {
					try (InputStream in = file.getInputStream(entry)) {
						raw = in.readAllBytes();
					}
				}
			} catch (Throwable e) {
				// zip abîmé ou en cours d'écriture : on essaie les autres sources
			}
		}
		if (raw == null && BUNDLED.containsKey(pack.id)) {
			try (InputStream in = PackIcons.class.getResourceAsStream(BUNDLED.get(pack.id))) {
				if (in != null) raw = in.readAllBytes();
			} catch (Exception e) {
				// absente du mod
			}
		}
		if (raw == null && ICON_URLS.containsKey(pack.id)) raw = ModrinthPack.fetch(ICON_URLS.get(pack.id));
		if (raw == null) return null;
		if (raw.length > 8 && raw[1] == 'P' && raw[2] == 'N' && raw[3] == 'G') return raw;
		try {
			// Autre format (icône GIF de Modrinth) : converti en PNG
			BufferedImage image = ImageIO.read(new ByteArrayInputStream(raw));
			if (image == null) return null;
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, "png", out);
			return out.toByteArray();
		} catch (Throwable e) {
			return null;
		}
	}
}
