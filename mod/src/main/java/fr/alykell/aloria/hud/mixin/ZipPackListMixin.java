package fr.alykell.aloria.hud.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Packs en .zip (packs des serveurs, ItemsAdder…) : pour chaque type de fichier cherché (textures, modèles, polices,
 * sons…), le jeu relit la liste complète du zip, et ses fils font la queue car un zip ne se parcourt qu'un fil à la
 * fois : ~24 s avec le pack de Lostgard (2026-12-01). Ici la liste est lue une seule fois par pack, rangée par
 * « assets/<espace>/ » et triée, puis chaque recherche ne prend que les fichiers du bon dossier.
 */
@Mixin(FilePackResources.class)
public abstract class ZipPackListMixin {
	//#if MC >= 12002
	@Shadow
	private String addPrefix(String path) {
		throw new AssertionError();
	}
	//#endif

	/** Dossier d'un « overlay » du pack devant le chemin (depuis la 1.20.2) */
	@Unique
	private String aloria$prefix(String path) {
		//#if MC >= 12002
		return addPrefix(path);
		//#else
		//$$ return path;
		//#endif
	}

	@Unique
	private ZipFile aloria$indexedZip;
	@Unique
	private Map<String, NavigableMap<String, ZipEntry>> aloria$index;

	@Inject(method = "listResources", at = @At(value = "INVOKE", target = "Ljava/util/zip/ZipFile;entries()Ljava/util/Enumeration;"), cancellable = true)
	private void aloria$fastList(PackType type, String namespace, String directory, PackResources.ResourceOutput output, CallbackInfo ci,
			@Local ZipFile zipFile) {
		ci.cancel();
		String root = aloria$prefix(type.getDirectory() + "/" + namespace + "/");
		String prefix = root + directory + "/";
		NavigableMap<String, ZipEntry> entries = aloria$index(zipFile).get(root);
		if (entries == null) return;
		for (Map.Entry<String, ZipEntry> e : entries.subMap(prefix, true, prefix + Character.MAX_VALUE, false).entrySet()) {
			Identifier id = Identifier.tryBuild(namespace, e.getKey().substring(root.length()));
			if (id != null) output.accept(id, IoSupplier.create(zipFile, e.getValue()));
		}
	}

	/** Fichiers du zip rangés par « <préfixe>assets/<espace>/ » (lus une fois ; le zip change à chaque rechargement) */
	@Unique
	private synchronized Map<String, NavigableMap<String, ZipEntry>> aloria$index(ZipFile zipFile) {
		if (aloria$index != null && aloria$indexedZip == zipFile) return aloria$index;
		Map<String, NavigableMap<String, ZipEntry>> index = new HashMap<>();
		String base = aloria$prefix("");
		Enumeration<? extends ZipEntry> all = zipFile.entries();
		while (all.hasMoreElements()) {
			ZipEntry entry = all.nextElement();
			if (entry.isDirectory()) continue;
			String name = entry.getName();
			if (!name.startsWith(base)) continue;
			int type = name.indexOf('/', base.length());
			int namespace = type < 0 ? -1 : name.indexOf('/', type + 1);
			if (namespace < 0) continue;
			index.computeIfAbsent(name.substring(0, namespace + 1), k -> new TreeMap<>()).put(name, entry);
		}
		aloria$indexedZip = zipFile;
		aloria$index = index;
		return index;
	}
}
