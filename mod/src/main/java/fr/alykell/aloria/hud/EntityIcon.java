package fr.alykell.aloria.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
//#if MC < 12109
//$$ import org.joml.Quaternionf;
//#endif
//#if MC >= 12002 && MC < 12109
//$$ import org.joml.Vector3f;
//#endif

/**
 * Créature en 3D dans un cadre du HUD, comme le joueur dans l'inventaire, tournée de trois quarts.
 * Depuis la 1.21.6 elle est dessinée à part (« picture in picture ») en coordonnées d'écran : la matrice
 * de l'interface (place et taille du module) est donc appliquée ici au cadre.
 */
public final class EntityIcon {
	/** Souris fictive loin à gauche du cadre : la créature se tourne d'environ 30° */
	private static final float TURN = 200;

	private EntityIcon() {
	}

	/**
	 * Échelle de la créature (attribut et âge) : le cadre est calculé sur la taille d'un adulte,
	 * un bébé paraît donc plus petit, comme dans le monde.
	 */
	private static float adultScale(LivingEntity e) {
		//#if MC >= 12005
		return Math.max(0.01f, e.getScale() * e.getAgeScale());
		//#else
		//$$ return Math.max(0.01f, e.getScale());
		//#endif
	}

	/** Hauteur et largeur d'un adulte d'échelle 1, en blocs */
	private static float visualHeight(LivingEntity e) {
		return Math.max(0.1f, e.getBbHeight() / adultScale(e));
	}

	private static float visualWidth(LivingEntity e) {
		return Math.max(0.1f, e.getBbWidth() / adultScale(e));
	}

	public static void draw(GuiGraphicsExtractor g, LivingEntity e, int x, int y, int w, int h) {
		// Un peu plus large que la boîte de collision : queues, têtes et pattes en débordent
		float size = Math.min(w / (visualWidth(e) * 1.4f), h / (visualHeight(e) * 1.1f));
		//#if MC >= 12106
		var p0 = g.pose().transformPosition(x, y, new org.joml.Vector2f());
		var p1 = g.pose().transformPosition(x + w, y + h, new org.joml.Vector2f());
		int x0 = Math.round(p0.x);
		int y0 = Math.round(p0.y);
		int x1 = Math.round(p1.x);
		int y1 = Math.round(p1.y);
		size *= g.pose().m00();
		float cx = (x0 + x1) / 2f;
		float cy = (y0 + y1) / 2f;
		//#else
		//$$ float cx = x + w / 2f;
		//$$ float cy = y + h / 2f;
		//#endif

		//#if MC >= 260000
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, Math.max(1, Math.round(size)), 0.0625f, cx - TURN, cy, e);
		//#elseif MC >= 12109
		//$$ InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, Math.max(1, Math.round(size)), 0.0625f, cx - TURN, cy, e);
		//#else
		//$$ // Avant 1.21.9 le rendu lit les angles de l'entité elle-même : on les change le temps du dessin
		//$$ float turn = (float) Math.atan(TURN / 40.0f);
		//$$ Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		//$$ Quaternionf camera = new Quaternionf();
		//$$ float bodyRot = e.yBodyRot;
		//$$ float yRot = e.getYRot();
		//$$ float xRot = e.getXRot();
		//$$ float headRotO = e.yHeadRotO;
		//$$ float headRot = e.yHeadRot;
		//$$ e.yBodyRot = 180.0f + turn * 20.0f;
		//$$ e.setYRot(180.0f + turn * 40.0f);
		//$$ e.setXRot(0);
		//$$ e.yHeadRot = e.getYRot();
		//$$ e.yHeadRotO = e.getYRot();
		//#if MC >= 12106
		//$$ float scale = e.getScale();
		//$$ Vector3f translation = new Vector3f(0, e.getBbHeight() / 2.0f + 0.0625f * scale, 0);
		//$$ InventoryScreen.renderEntityInInventory(g, x0, y0, x1, y1, size / scale, translation, rotation, camera, e);
		//#elseif MC >= 12005
		//$$ float scale = e.getScale();
		//$$ Vector3f translation = new Vector3f(0, e.getBbHeight() / 2.0f + 0.0625f * scale, 0);
		//$$ InventoryScreen.renderEntityInInventory(g, cx, cy, size / scale, translation, rotation, camera, e);
		//#elseif MC >= 12002
		//$$ Vector3f translation = new Vector3f(0, e.getBbHeight() / 2.0f + 0.0625f, 0);
		//$$ InventoryScreen.renderEntityInInventory(g, cx, cy, Math.max(1, Math.round(size)), translation, rotation, camera, e);
		//#else
		//$$ // 1.20.1 : la position donnée est celle des pieds
		//$$ InventoryScreen.renderEntityInInventory(g, Math.round(cx), Math.round(cy + e.getBbHeight() * size / 2), Math.max(1, Math.round(size)), rotation, camera, e);
		//#endif
		//$$ e.yBodyRot = bodyRot;
		//$$ e.setYRot(yRot);
		//$$ e.setXRot(xRot);
		//$$ e.yHeadRotO = headRotO;
		//$$ e.yHeadRot = headRot;
		//#endif
	}
}
