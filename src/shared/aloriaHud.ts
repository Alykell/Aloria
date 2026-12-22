import { friendsSupported } from './loaders'

/** Versions de Minecraft compatibles avec le mod Aloria HUD (voir mod/src/main/resources/fabric.mod.json) */
export const ALORIA_HUD_MC_VERSIONS = ['1.8.9', '1.20.1', '1.20.4', '1.21.1', '1.21.4', '1.21.8', '1.21.11', '26.2', '26.3']

/** Versions où Aloria HUD existe sous Forge (mod-forge : le code du mod 1.8.9, converti pour Forge) */
export const ALORIA_HUD_FORGE_VERSIONS = ['1.8.9']

/** Aloria HUD existe-t-il pour ce chargeur et cette version ? */
export function hudAvailable(loader: string, gameVersion: string): boolean {
  if (loader === 'forge') return ALORIA_HUD_FORGE_VERSIONS.includes(gameVersion)
  return loader === 'fabric' && ALORIA_HUD_MC_VERSIONS.includes(gameVersion)
}

/** Versions de Minecraft de LG-HUD, le mod d'Aloria pour le serveur Lostgard (lg-hud/, Fabric seulement) */
export const LG_HUD_MC_VERSIONS = ['26.2']

export const lgHudAvailable = (loader: string, gameVersion: string): boolean => loader === 'fabric' && LG_HUD_MC_VERSIONS.includes(gameVersion)

/** Versions proposées pour ce chargeur, en toutes lettres (« 1.8.9, 1.20.1… et 26.3 ») ; `and` est le « et » de la langue voulue */
export function hudVersionsLabel(loader: string, and: string): string {
  if (loader === 'forge') return ALORIA_HUD_FORGE_VERSIONS.join(', ')
  return `${ALORIA_HUD_MC_VERSIONS.slice(0, -1).join(', ')} ${and} ${ALORIA_HUD_MC_VERSIONS.at(-1)}`
}

/**
 * Depuis la 1.21.11, Minecraft n'a plus hasPermission(int), qu'e4mc appelle encore : sans le correctif d'Aloria HUD
 * (CommandPermissionCompatMixin), le serveur plante dès qu'un joueur se connecte
 */
export function needsE4mcCompat(gameVersion: string): boolean {
  const [major, minor, patch] = gameVersion.split('.').map(Number)
  return major >= 26 || (major === 1 && (minor > 21 || (minor === 21 && (patch || 0) >= 11)))
}

/**
 * e4mc utilisable sans planter : il existe à partir de la 1.17, mais ses versions récentes appellent une méthode
 * retirée du jeu (hasPermission) dès qu'un joueur se connecte. Aloria HUD la remet (CommandPermissionCompatMixin) :
 * depuis la 1.21.11, e4mc demande donc Fabric et une version où Aloria HUD existe.
 */
export function e4mcSupported(loader: string, gameVersion: string): boolean {
  if (!['fabric', 'forge', 'neoforge'].includes(loader) || !friendsSupported(gameVersion)) return false
  return !needsE4mcCompat(gameVersion) || hudAvailable(loader, gameVersion)
}

/** « Jouer avec des amis » dans un profil : en 26.x, le correctif vient d'Aloria HUD, qui doit donc être activé */
export function friendsUsable(profile: { loader: string; aloriaHud?: boolean }, gameVersion: string): boolean {
  if (!e4mcSupported(profile.loader, gameVersion)) return false
  return !needsE4mcCompat(gameVersion) || profile.aloriaHud !== false
}
