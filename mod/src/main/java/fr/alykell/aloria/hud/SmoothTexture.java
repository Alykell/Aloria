package fr.alykell.aloria.hud;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Texture de police qu'on peut passer en filtrage doux (voir FontTextureMixin). */
public interface SmoothTexture {
	/** Vues (GpuTextureView) des planches lissées : depuis la 1.21.11, l'interface choisit le filtre lettre par lettre */
	Set<Object> VIEWS = Collections.newSetFromMap(new WeakHashMap<>());

	void aloria$smooth();
}
