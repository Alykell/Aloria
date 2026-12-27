# Aloria — notes pour Claude

Launcher Minecraft perso d'Alykell (« Aloria Client »), répondre **en français**.
Electron 44 + electron-vite + React 19 + TypeScript (`src/`), mod Fabric **Aloria HUD** (`mod/`) de la 1.20.1 à la 26.3, et en 1.8.9 (`mod-legacy/`, Legacy Fabric ; `mod-forge/`, même code pour Forge).
Données du jeu : `%APPDATA%\.aloria` (profils, instances, `shared/` = serveurs et jeux de réglages communs).
Dossier d'un profil : `instances/<nom du profil>` (champ `dir`, renommé avec le profil ; anciens profils migrés au démarrage),
toujours via `gameDirOf(id)` ; profils de test : `instances/<id>`. En développement, `ALORIA_ROOT=<dossier>` remplace `.aloria`
(le launcher installé partage le vrai : la migration des dossiers ne tourne en dev que sur un `.aloria` de test).

## Langues (launcher)
- Textes dans `src/shared/i18n/fr.ts` (référence) et `en.ts` (mêmes clés, sinon la compilation échoue). Interface : `t('clé', { param })`
  de `src/renderer/src/i18n.ts` ; processus principal (erreurs, statut, Discord) : `tm()` de `src/main/i18n.ts`.
- `Settings.language` absent = premier lancement (choix de la langue, celle de Windows présélectionnée) ; un `settings.json` déjà
  là sans langue = français (joueurs d'avant). Le premier choix règle aussi `lang` de « Mes réglages » s'il n'en a pas.
- Mods : langue **du jeu**. Textes dans `mod/src/main/resources/assets/aloriahud/lang/{en_us,fr_fr}.json` (clés `aloriahud.*`),
  lus par `Tr.tr("clé sans préfixe", args)` (`%s`, `%%`) ; le nom d'un module est `module.<id>`. `mod-legacy` et `mod-forge` en
  font leurs `.lang` à la construction (une seule source). `checkModuleIds` vérifie les identifiants et leurs noms dans les deux langues.
- Captures en anglais : `ALORIA_CAPTURE_LANG=en` (remet la langue et le thème d'avant à la fin : `.aloria` n'est pas isolé par `ALORIA_USER_DATA`).

## Publication
- Changer `version` dans `package.json`, commit, `git tag vX.Y.Z`, push du tag → GitHub Actions
  (`.github/workflows/release.yml`) compile le mod pour chaque version, construit l'installeur, publie
  (brouillon créé avant l'envoi des fichiers, sinon doublons). `npm run dist` en local échoue (Windows bloque l'exe non signé).
- Le commit de version s'écrit « vX.Y.Z : nouveauté, autre nouveauté » : la CI en tire l'annonce postée dans #annonces
  du Discord d'Aloria (secret `DISCORD_WEBHOOK_URL` ; bot et webhook : `%USERPROFILE%\.aloria-discord-token\`).
  Mettre dans le corps du commit une ligne « - … » par nouveauté, en phrases simples pour les joueurs (pas de jargon) :
  l'annonce les reprend telles quelles (sinon elle découpe le titre aux virgules hors parenthèses).
- « [en attente] » dans le commit de version : construit mais gardé en brouillon, sans annonce ; publier = relancer le job `publish` seul
  (`gh run rerun --job <id>`).
- Le launcher installé se met à jour seul. Windows (contrôle intelligent des applications) bloque l'installeur non signé :
  mise à jour **légère** d'abord (`src/main/lightUpdate.ts` : app.asar + jars de `aloria-light.json`, remplacés par
  Aloria.exe en mode Node), l'installeur complet (electron-updater) seulement si Electron change.

## Mod multi-version (`mod/`)
- Code écrit pour **26.3** (référence). `./gradlew build -Pminecraft_version=1.21.11` : `buildSrc/PreprocessTask` copie le code
  dans `build/preprocessed/<version>` en activant les blocs `//#if MC >= 12109` … `//#else` / `//$$ code` … `//#endif`
  (1.21.11 = 12111, 26.3 = 260300), puis applique les renommages de `build.gradle` (`renameSteps` : chaque liste vaut pour
  toutes les versions sous son seuil, ex. `GuiGraphicsExtractor => GuiGraphics`). Dessin 2D qui diffère : classe `Gfx`.
- Code compatible Java 17 (1.20.x) : pas de `Math.clamp` (→ `Mth.clamp`), ni `getFirst/addFirst/removeLast` sur les listes.
- Avant 1.21 les polices TTF passent par STB : `processResources` agrandit leur `size` (rapport hhea).
- Versions, Fabric API et Java : table `targets` de `mod/build.gradle` ; liste côté launcher : `src/shared/aloriaHud.ts`.
- 1.21.x obfusqué (plugin `fabric-loom-remap`, noms Mojang au build) : pas de réflexion par nom à l'exécution → invokers mixin.
- Sources décompilées : `./gradlew genSources -Pminecraft_version=X` (jar `-sources` dans `.gradle/loom-cache/minecraftMaven`).

## Menus d'Aloria HUD (mod/ et mod-legacy, même présentation)
- `HudMenuScreen` : barre latérale (Tous, Infos, PvP, Rendu, Écran du jeu | Packs, Général), une couleur par catégorie
  (`Theme.CAT_*`, neutres `Theme.UI_*`, `accent` d'AloriaScreen) ; ne pas toucher aux couleurs des modules eux-mêmes.
  Rendu = ancien écran Visuel : cartes Mains/Bouclier/Totem/Brouillard → `VisualScreen(parent, section)`, interrupteurs Luminosité/Citrouille.
- Packs : `ModrinthPack.ALL` (Modrinth, pack généré par `AloriaPacks`, ou pack « en code » comme Feu bas) ; cochés puis
  `applyAll` = un seul rechargement (bouton Appliquer ou sortie de la page).
- Ancrage : `ModuleSettings.anchor/autoAnchor` (x, y = point d'ancrage ; `migrate()` convertit les anciens réglages sans bouger).
- Éléments du jeu (scoreboard, chat, barres de boss) : `GameElementModule` + `GameElements` + mixins, ancre imposée, x < 0 = place habituelle.
- Auto-test : supprimer `config/aloria-hud.json` du profil de test avant (sinon échecs dus à l'ancienne config) ;
  « souris du jeu (NaN, NaN) » dans le journal = clic perdu par le test, pas un bug du mod.

## Mod 1.8.9 (`mod-legacy/`)
- Projet séparé : Legacy Fabric (meta.legacyfabric.net, même format que Fabric ; le launcher l'utilise avant 1.14),
  Java 8, noms **Yarn** (`MinecraftClient`, `DrawableHelper`…), pas de Fabric API (tout en mixins). `./gradlew build` dans `mod-legacy`.
- Mêmes modules, menus et réglages que le mod moderne ; `ModuleSettings`/`GlobalSettings`/`VisualSettings` sont copiés depuis
  `mod/` à la construction (même fichier JSON). Dessin via `G` (mêmes noms que l'API moderne). Pas de polices TTF ni d'écran Visuel.
- Auto-test : profil `selftest189f` (Legacy Fabric 1.8.9, lance la démo) ; captures dans `<dossier>/screenshots`.

## Mod 1.8.9 sous Forge (`mod-forge/`)
- **Pas de code à lui** hormis les mixins (`mod-forge/src/main/java/.../mixin`, noms MCP, Mixin 0.7 embarqué dans le jar)
  et `aloriahud.mixins.json` : `buildSrc/RemapSourcesTask` reprend `mod-legacy/src/main/java` (sans ses mixins) à chaque
  compilation, active les blocs `//#if FORGE` (code Forge en `//$$`, le `//#else` = Fabric) puis convertit Yarn → MCP
  avec Mercury. Toute modif du mod 1.8.9 se fait donc dans `mod-legacy` ; un nouveau mixin s'écrit dans les deux projets.
- Outils : `gg.essential.loom` (Forge 1.8.9.2318, MCP stable_22). `mod-legacy` doit avoir été compilé avant (cache Yarn).
- Forge remplace le HUD du jeu par `GuiIngameForge` ; Mixin 0.7 n'injecte dans un constructeur qu'au `RETURN`.
- Auto-test : profil `selftest189forge` (OptiFine M5 dans ses mods, pour vérifier la compatibilité) ; `selftest1122forge` = Forge seul.

## LG-HUD (`lg-hud/`, serveur Lostgard)
- Mod à part, 26.2 seulement, Aloria HUD **facultatif** (Fabric API suffit : marche aussi avec Lunar ou un autre launcher) ; actif sur `*.lostgard.fr`.
  Mixins facultatifs (`required: false`) : si un autre client a changé la barre du haut, les boosters continuent.
  Construit par la CI (`assemble`) et livré dans `resources/mods` comme Aloria HUD. Onglet « Mods par Aloria » de la Bibliothèque
  (`AloriaMods.tsx`, `aloriaMods()` de `src/main/game/aloriaHud.ts`), réglage `Profile.lgHud`, recopié en `lg-hud.jar` à chaque lancement,
  avec ou sans Aloria HUD. Un `lg-hud-*.jar` mis à la main est retiré et pris en charge (`adoptLgHud`) : pour essayer une version non
  publiée avec le launcher installé, remplacer le jar de `Programs/Aloria/resources/mods`. Nouvelle version de Minecraft : `LG_HUD_MC_VERSIONS`.
- `AloriaLink` : avec Aloria HUD, boosters dans son module Effets (`EffectsModule.addSource`) ; sans lui, `BoosterHud`. Construire `mod` en 26.2 avant.
- `BoosterHud` (dessin façon module Effets) et `BoosterScreen` (place, taille, style : `/lghud` ou `/options`), réglages dans `Options`.
- `Boosters` : boosters de `/boosters`, par identifiant ItemsAdder ; départ par le
  message du chat, recalage par le menu, heures de fin dans `<profil>/lg-hud/boosters-<uuid>.json` (le temps s'écoule hors ligne).
- `Egg` (œuf dans l'inkubatar : chat, menu, texte flottant ; `oeuf-<uuid>.json`) et `TopBar` : case ajoutée au bout de la barre du haut
  (nom de boss bar MythicHUD, 4 couches centrées par des espaces négatifs), objet dessiné à la place de l'icône ; test avec de fausses polices.
- `Pets` (expéditions et niniche, `familiers-<uuid>.json`) : autres cases de `TopBar`, couleur = nombre restant (3 rouge, 2 orange, 1 jaune, fini vert).
  Le texte flottant des expéditions ne donne que le **premier** retour, celui de la niniche le dernier ; les départs viennent du chat.
- Scoreboard des familiers et gros messages retirés le 2026-12-26 (surplus, le staff compte le faire) ; code dans b5f665e.
- `OptionsScreen` : bouton LG-HUD ajouté dans `/options` et son sous-menu (`Options`, `options.json`), rien n'est envoyé au serveur ;
  `PackItems` : textures du pack (boutons, logo, Griffor pour la niniche), numéros relevés ou objet vu en jeu.
- `Spy` (`src/espion`, mod à part jamais livré : `./gradlew espionJar` → `build/espion`, à mettre à côté de LG-HUD ; `/lgespion`, éteint par défaut) : note ce que le serveur envoie dans `<profil>/lg-hud/espion-<date>.txt` (tout le chat : privé).
- Un seul test : `LGHUD_TEST=Pets` (Spy, Boosters, Egg) ; `LGHUD_ALORIA=1` : avec Aloria HUD (vérifier les boosters dans les deux cas).
- Test : `./gradlew runClientGameTest --offline` dans `lg-hud` (~1 min 15, vrai jeu ; captures dans `build/run/clientGameTest/screenshots`).
  Côté launcher : `ALORIA_ROOT=<test> ALORIA_TEST_MODCHECK=lghud:26.2` (+ `ALORIA_TEST_LGHUD_CAPTURE=<dossier>`).

## Forge dans le launcher
- `src/main/game/forge.ts` : jusqu'à la 1.12.2, JSON de version + jar de Forge extrait de l'installeur ; à partir de la
  1.13, installeur récent exécuté par `processors.ts` (comme NeoForge). Id `forge-<version maven>`. Proposé en premier
  avant Sodium/Iris (`prefersForge`, `src/shared/loaders.ts`).
- NeoForge (1.20.2+) : `src/main/game/neoforge.ts` (« 21.1.259 » → 1.21.1, « 26.3.0.75 » → 26.3), id `neoforge-<version>`.
  `processors.ts` fait tourner les « processors » de l'installeur (jeu patché) avec le Java de la version : ~1 min la première fois.
  Le jar vanilla est copié sous `versions/<id>/<id>.jar` (`-DignoreList=…${version_name}.jar`). Pas d'Aloria HUD en NeoForge.
- Auto-tests : `selftestneo1211` (NeoForge 1.21.1), `selftestforge1201` (Forge 1.20.1), en démo comme les autres.
- OptiFine n'est pas redistribuable : le joueur le télécharge, « Ajouter OptiFine » (bibliothèque) le range dans `mods`.

## Modpacks et dépendances
- Mise à jour d'un modpack (fiche du profil) : `updateModpack` (`src/main/modrinth/modpack.ts`) s'appuie sur `aloria-modpack.json`
  du profil (fichiers et configs de la version installée, SHA-1) ; sans lui, l'ancienne version est retéléchargée depuis Modrinth.
  Test : `ALORIA_ROOT=<test> ALORIA_TEST_MODPACK=fabulously-optimized` (journal `[modpack-test]`).
- Avant chaque lancement, `src/main/game/modCheck.ts` cherche les mods demandés mais absents (fabric.mod.json, mods.toml,
  neoforge.mods.toml, jars embarqués ; + dépendances Modrinth des mods ajoutés par le joueur, pas ceux d'un modpack).
  Test : `ALORIA_ROOT=<test> ALORIA_TEST_MODCHECK="fabric:1.21.1,neoforge:1.21.1,modpack:create_plus"` (journal `[modcheck-test]`).
- Sauvegardes des mondes solo : `src/main/worldBackups.ts`, zips dans `<profil>/aloria-backups/<monde>` (hors export) ; après chaque
  partie (mondes modifiés, 5 automatiques gardées), avant une mise à jour de modpack qui change la version du jeu, ou à la main.
  Test : `ALORIA_ROOT=<test> ALORIA_TEST_WORLDS=1` (journal `[worlds-test]`).
- Import de profils (bouton « Importer » : .mrpack, .zip CurseForge, zip Prism/MultiMC/Aloria) : `importProfileFile` de `src/main/index.ts`.
  Test : `ALORIA_ROOT=<test> ALORIA_TEST_IMPORT=<dossier de fichiers>` (journal `[import-test]`, profils supprimés ensuite).

## Minecraft Bedrock (carte dans Profils, Windows)
- `src/main/bedrock/` : `game` (détection `Get-AppxPackage Microsoft.MinecraftUWP`, lien `minecraft:`, suivi de `Minecraft.Windows.exe`
  pour le temps de jeu, Discord et les sauvegardes ; `.aloria/bedrock/bedrock.json`), `worlds` (`%APPDATA%\Minecraft Bedrock\Users\<joueur>\games\com.mojang`,
  export/import `.mcworld`), `packs` (`.mcpack`/`.mcaddon` dans `Users\Shared`, ressources activées partout par `global_resource_packs.json`).
  Sauvegardes : `worldBackups.ts` avec l'id `bedrock` (zips dans `.aloria/bedrock/backups`). Carte cachée si Bedrock est absent.
- Test : `ALORIA_ROOT=<test> ALORIA_BEDROCK_ROOT=<test> ALORIA_TEST_BEDROCK=1` (journal `[bedrock-test]`) ; jamais sur le vrai dossier Bedrock.
- Version : le Store dit « 1.26.6005.0 », le jeu « 26.60 » (numérotation par année depuis 2026).
- Crossplay (`ServerInput.bedrock`, Paper 1.20.5+) : `src/main/server/crossplay.ts` met Geyser + Floodgate (API download.geysermc.org)
  et ViaVersion (Modrinth, serveur plus ancien que `GEYSER_JAVA`) dans `plugins/` (préfixe `aloria-`), port UDP `bedrockPort` (19132+).
  Geyser en **NetherNet** (seule connexion du jeu depuis le 27/10/2026 ; RakNet répond aux pings mais le jeu refuse : « Terracotta »).
  Avec playit (agent **playitd v1.2.0**, le seul qui relaie NetherNet) : tunnel `aloria-<id>-bedrock` de type `nethernet` (UDP),
  créé **avant** le serveur (`prepareCrossplay`) ; jeton `nethernet_token` lu dans `/tunnels/list` → Geyser `signaling.mode: hybrid`,
  `nxs.endpoint: https://nethernet.playit.gg`, STUN coupé (signalisation de playit pour internet, celle de Geyser pour ce PC/Wi-Fi).
  Les joueurs tapent le nom du tunnel et le port **19132**. Pas de SRV en Bedrock : `<nom>.aloriamc.fr` ne sert qu'à Java.
  Compte playit gratuit : 4 tunnels TCP (Java) au plus, les UDP à part. Floodgate préfixe les pseudos d'un « . ».
  Liste blanche : un joueur Bedrock n'a d'UUID (usercache.json) qu'après une 1re connexion → `inviteBedrockPlayer` (runner) coupe
  la liste blanche 5 min pour « .Pseudo », l'ajoute à son arrivée, renvoie les autres non autorisés, la remet (aussi à l'arrêt).
  `<nom>.aloriamc.fr` impossible en Bedrock : la signalisation de playit est en HTTPS et refuse tout nom hors `*.tun.ply.gg`.
  Test : `ALORIA_TEST_SERVER=paper:26.3 ALORIA_TEST_SERVER_BEDROCK=1` (+ `_TUNNEL=playit`, playit.json copié dans le `.aloria` de test) :
  signalisation locale + inscription chez playit (« Registered with the external signaling service ») (journal `[crossplay-test]`).

## Serveurs (page « Serveurs »)
- Icône près de l'horloge (`src/main/tray.ts`) : clic = fenêtre, clic droit = fermer une partie, arrêter un serveur, tout arrêter, quitter.
  Icônes chargées par `?asset` depuis `resources/` (listées dans `files` d'electron-builder.yml, sinon absentes de l'app.asar).
- `src/main/server/` : `store` (servers.json, `%APPDATA%\.aloria\servers\<id>`), `install` (Vanilla, Fabric, Paper via fill.papermc.io,
  Forge/NeoForge via `--installServer`), `runner` (processus, console, TPS par `/tick query` caché, sauvegardes), `stats` (RAM/CPU),
  `playit` (API api.playit.gg + service playitd v1.2.0), `manage` (server.properties, joueurs), `content` (mods/plugins Modrinth), `backups`.
- e4mc (adresse gratuite, Fabric/Forge/NeoForge ≥ 1.17) plante en 26.x (`hasPermission(int)` retiré) : `CommandPermissionCompatMixin`
  d'Aloria HUD le corrige ; le mod est donc aussi copié sur les serveurs Fabric 26.x (`fabric.mod.json` environment `*`).
- Tests : `ALORIA_TEST_SERVER="fabric:26.3,paper:1.21.11"` (+ `_COMMAND`, `_BACKUP=1`, `_EARLYSTOP=1`, `_BREAK=1`, `_PROFILE=1`, `_JOIN=selftest` avec `ALORIA_TEST_DEMO=1`,
  `_KEEP=1`) ; captures : `ALORIA_CAPTURE_SERVERS=<dossier>` (+ `ALORIA_CAPTURE_SERVERS_TYPE="paper:1.21.11:playit"`).
  Ne pas toucher aux serveurs de l'utilisateur (« Survie entre pote », « dfvdfv »).
- Serveur depuis un modpack : `ALORIA_TEST_SERVER_MODPACK=<projet ou cf:<id>>` (dernière version, jusqu'au démarrage ; mods à télécharger
  à la main cherchés dans `ALORIA_TEST_DOWNLOADS`). RLCraft (`cf:285109`) testé le 2026-10-23 : TickProfiler (LibLoader → jcenter fermé) retiré.
- Adresse au choix `<nom>.aloriamc.fr` (domaine OVH, DNS Cloudflare) : `src/main/server/address.ts` → Worker (`worker/src/addresses.ts`,
  table `addresses`, secret `DNS_TOKEN` = ligne 3 du fichier de jetons) qui réserve le nom (compte vérifié, 4 max) et crée le SRV
  `_minecraft._tcp.<nom>` vers le tunnel playit à chaque démarrage. Le jeu ne cherche le SRV que sur le port 25565 ; pas e4mc
  (le jeu envoie la cible avec son point final, que le relais d’e4mc ne reconnaît pas ; playit l'accepte, avec ou sans).
  Les DNS des joueurs gardent jusqu'à 30 min (TTL négatif) un « n'existe pas » obtenu serveur éteint : Aloria HUD demande donc
  le SRV des `*.aloriamc.fr` à 1.1.1.1/8.8.8.8 (`AloriaSrv`, partagé avec mod-legacy/mod-forge ; `AloriaAddressMixin`).
  Le relais playit coupe un handshake dont le nom est `<nom>.aloriamc.fr` (ECONNRESET), il ne prend que `<tunnel>.tun.ply.gg`.
  Test : `ALORIA_TEST_SERVER=paper:26.3 ALORIA_TEST_SERVER_TUNNEL=playit ALORIA_TEST_SERVER_ADDRESS=<nom> ALORIA_TEST_SERVER_JOIN=selftest
  ALORIA_TEST_DEMO=1` (compte actif, launcher installé **fermé**, sans `ALORIA_USER_DATA` ; journal `[address-test]` avec ping et
  connexion bruts selon le nom envoyé ; `_JOIN_VIA=tunnel` rejoint par l'adresse playit) ; captures : `ALORIA_CAPTURE_SERVERS_ADDRESS=<nom>`.
- Bouton « Mettre à jour » des mods/plugins (onglet Mods/Plugins) : `checkServerContentUpdates`/`updateServerContent` de `content.ts`
  (jars mis à la main reconnus par SHA-1 Modrinth puis empreinte CurseForge, mauvais chargeur lu dans le jar, anciens jars dans
  `<serveur>/aloria-old/<dossier>`). Test : `ALORIA_ROOT=<test> ALORIA_TEST_SERVER_UPDATE=paper:1.21.1:1.21.11` (journal `[update-test]`).
- Crashs connus expliqués simplement (carte d'erreur + console) : `src/main/server/crashHints.ts`.

## Cosmétiques et temps de jeu
- Temps de jeu des profils (`Profile.playTimeMs`, affiché sur les cartes) : compté chaque minute par `controller.ts`, modifiable sur le PC → affichage seulement.
- Worker Cloudflare `worker/` (https://aloria-cosmetics.aloria-client.workers.dev, base D1 `aloria-cosmetics`, `schema.sql`) : catalogue
  (`CATALOG`), cosmétiques possédés/équipés, temps de jeu qui débloque (battement `/heartbeat` chaque minute pendant une partie, 60 s au plus).
  Déploiement : `CLOUDFLARE_API_TOKEN` / `CLOUDFLARE_ACCOUNT_ID` (lignes 1 et 2 de `%USERPROFILE%\.aloria-cloudflare-token\token.txt`), `npx wrangler@4.40.0 deploy` dans `worker/`.
- Connexion (`src/main/cosmetics.ts`) : certificat de joueur Mojang + message signé, vérifiés par le Worker (clés `worker/src/mojangKeys.ts`) ;
  Mojang refuse `hasJoined` depuis Cloudflare (403). Test : `ALORIA_TEST_COSMETICS=1` (compte actif, journal `[cosmetics-test]`, sans `ALORIA_USER_DATA`).
- Statistiques privées (`/stats` du Worker, `worker/src/stats.ts` + `stats.html`, tables de `worker/stats.sql` et `stats-versions.sql`) : pour Alykell seul, secret
  `STATS_PASSWORD` (copie dans `%USERPROFILE%\.aloria-cloudflare-token\stats-password.txt`). Toute donnée gardée en plus, ou une durée
  changée, se dit d'abord dans `site/confidentialite.html` et `site/en/privacy.html`. Téléchargements lus sur GitHub par le navigateur.
- Textures : `node scripts/cosmetics-textures.mjs` (pixel art en code) → launcher, `mod/` et `mod-legacy/` (capes au format Mojang, élytres comprises ;
  chapeaux en « box UV » 64×32). Page : `CosmeticsPage.tsx` + `renderer/src/cosmetics.ts` (cubes des chapeaux, mêmes que le mod).
- En jeu : `cosmetics/Cosmetics` (demande `/players?uuids=` au Worker, gardé 1 min ; ids inconnus ignorés), `HatLayer` (mod/) ou `HatFeature`
  (mod-legacy, `//#if FORGE` pour les méthodes redéfinies), `CapeMixin` + `PlayerRendererMixin` (1.8.9, dans mod-legacy et mod-forge).
  Un nouveau cosmétique : `CATALOG` du Worker + texture + `CAPES`/`HATS` (et cubes du chapeau dans les deux mods et le launcher).
  Auto-test : `-Daloriahud.selftest.cosmetics=1` en plus de `-Daloriahud.selftest=<dossier>` (captures 30/31 de face et de dos).

## Créations (packs de textures, page « Créations »)
- Packs dans `%APPDATA%\.aloria\packs\<id>` (pack.json + PNG au format commun : viseur 15×15, hotbar 182×22, sélection
  24×24, totem 16×16). `src/main/packs.ts` (stockage, jar du jeu, zip, activation dans options.txt) ;
  `src/renderer/src/packImages.ts` (conversion : sprites/hud depuis la 1.20.2, sinon icons.png/widgets.png recomposés).
- Test : `ALORIA_CAPTURE=… ALORIA_CAPTURE_PACK="Test Aloria"` crée un pack et l'installe dans selftest et selftest189f
  (penser à supprimer ensuite `%APPDATA%\.aloria\packs` et le pack des profils de test).

## Recettes (Créations → outil « Recettes »)
- Datapacks de recettes dans `%APPDATA%\.aloria\creations\datapacks\<id>.json` (format commun `Recipe`). `src/main/gameData.ts` lit le jar
  (items + noms fr_fr des assets, modèles/textures, tags, recettes, format par version) ; `datapackCreations.ts` écrit le zip au format de
  la version du profil dans `<profil>/datapacks/` (remis à jour à chaque enregistrement). Icônes 3D dessinées dans `renderer/src/itemIcons.ts`.
- Recettes du jeu supprimées (`removed`) : `filter` du pack.mcmeta (1.19+), avec les succès qui les citent (en 26.x les recettes sont
  un registre : une recette absente citée par un succès empêche le monde de charger) ; avant 1.19, fichier `{}` à leur place.
- Tests : `ALORIA_TEST_RECIPES="1.16.5,26.3"` (+ `_PROFILE=<id>` pour installer, puis lancer le profil et chercher « Couldn't parse » dans
  son latest.log) ; captures : `ALORIA_CAPTURE_RECIPES=<dossier>` (+ `_VERSION`). Vérifié en jeu en 26.3 et 1.20.1 le 2026-10-18.

## Pièges Minecraft 26.x (non obfusqué, noms Mojang)
- Rendu : `GuiGraphicsExtractor`, `extractRenderState` ; écrans : `mc.gui.setScreen(...)`.
- Touches = scancodes SDL ; souris : **gauche = 1, droit = 3** (`InputConstants.MOUSE_BUTTON_*`).
- `RenderPipeline` a changé de package entre 26.2 et 26.3 → un jar par version.
- Pas d'`ItemStack` sans monde chargé (« Components not bound »).

## Tests (mode développement, sans compte)
- Auto-test du HUD en jeu : profils `selftest` (26.3, monde `Demo_World`), `selftest<version sans points>` (12111, 1218, 1214…)
  (sans `--quickPlay` : l'auto-test passe l'écran d'accessibilité et clique « Jouer la démo ») et `selftest262` (menu seul) ;
  variables : `ALORIA_USER_DATA=<dossier temp>` (isole du launcher installé), `ALORIA_AUTOPLAY=1`,
  `ALORIA_TEST_DEMO=1`, `ALORIA_AUTOPLAY_PROFILE=selftest`, `ALORIA_DEBUG=1`,
  `ALORIA_EXTRA_JVM_ARGS="-Daloriahud.selftest=<dossier captures> [-Daloriahud.selftest.menu=1]"`,
  `ALORIA_EXTRA_GAME_ARGS="--quickPlaySingleplayer Demo_World"`, puis `npm run dev` ; résultats dans `logs/latest.log` (`[selftest]`).
- Captures du launcher jour/nuit : `ALORIA_CAPTURE=<dossier>` + `npm run dev`.
- Ne jamais toucher aux profils de l'utilisateur (`hudtest`, `2a1705be` « thereturn » en 26.2) pendant les tests.
