import { app } from 'electron'
import { existsSync } from 'node:fs'
import { copyFile, mkdir, readdir, rm, stat } from 'node:fs/promises'
import { basename, join } from 'node:path'
import { installContent, listInstalled } from '../modrinth/content'
import { isLegacyFabric } from './fabric'
import { sharedDir } from '../shared/presets'
import { paths } from './paths'
import { ALORIA_HUD_FORGE_VERSIONS, ALORIA_HUD_MC_VERSIONS, LG_HUD_MC_VERSIONS, hudAvailable, hudVersionsLabel, lgHudAvailable } from '../../shared/aloriaHud'
import type { AloriaMod, Profile } from '../../shared/types'
import { gameDirOf, getProfile, updateProfile } from '../profiles'
import { resolveVersionId } from './versions'
import { tm } from '../i18n'

const FABRIC_API = 'P7dR8mSH'
const JAR_NAME = 'aloria-hud.jar'
const LG_JAR_NAME = 'lg-hud.jar'
/** Mods livrés avec le launcher : gérés par le profil, ni listés dans la Bibliothèque ni vérifiés avant le lancement */
export const isManagedJar = (fileName: string) => fileName === JAR_NAME || fileName === LG_JAR_NAME

/**
 * Jar du mod pour cette version du jeu (aloria-hud-<version>+<minecraft>.jar). Il est livré avec le launcher ;
 * en développement on prend celui que Gradle vient de construire.
 */
export const bundledJar = (gameVersion: string, forge: boolean) => findJar('aloria-hud-', gameVersion, forge)

async function findJar(prefix: 'aloria-hud-' | 'lg-hud-', gameVersion: string, forge: boolean): Promise<string | null> {
  // En développement : mod moderne (mod/), mod 1.8.9 (mod-legacy/) et sa version Forge (mod-forge/) et LG-HUD (lg-hud/) construits par Gradle
  const dirs = app.isPackaged
    ? [join(process.resourcesPath, 'mods')]
    : ['mod', 'mod-legacy', 'mod-forge', 'lg-hud'].map((d) => join(app.getAppPath(), d, 'build', 'libs'))
  // aloria-hud-0.1.0+1.8.9.jar (Fabric) ou aloria-hud-0.1.0+1.8.9-forge.jar
  const suffix = `+${gameVersion}${forge ? '-forge' : ''}.jar`
  for (const dir of dirs) {
    if (!existsSync(dir)) continue
    const jar = (await readdir(dir)).find((f) => f.startsWith(prefix) && f.endsWith(suffix))
    if (jar) return join(dir, jar)
  }
  return null
}

export const hudEnabled = (profile: Profile) => (profile.loader === 'fabric' || profile.loader === 'forge') && profile.aloriaHud !== false

/** Fabric Loader minimal du mod (`fabricloader` de fabric.mod.json, dans mod/ et mod-legacy/) */
export const HUD_MIN_FABRIC_LOADER = '0.19.5'

/** « 0.19.2 » avant « 0.19.5 » (les suffixes type « +build » sont ignorés) */
export function olderThan(version: string, min: string): boolean {
  const parts = (v: string) => v.split(/[+-]/)[0].split('.').map((n) => parseInt(n, 10) || 0)
  const a = parts(version)
  const b = parts(min)
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    if ((a[i] ?? 0) !== (b[i] ?? 0)) return (a[i] ?? 0) < (b[i] ?? 0)
  }
  return false
}

/**
 * Met le mod dans le dossier mods du profil (avec Fabric API) ou l'en retire selon le réglage du profil.
 * Renvoie un avertissement si le mod ne peut pas être utilisé avec cette version du jeu.
 */
export async function syncAloriaHud(profile: Profile, gameVersion: string, gameDir: string): Promise<string | null> {
  const target = join(gameDir, 'mods', JAR_NAME)
  const forge = profile.loader === 'forge'
  const wanted = hudEnabled(profile) && hudAvailable(profile.loader, gameVersion)

  if (!wanted) {
    await rm(target, { force: true })
    return hudEnabled(profile) ? tm('err.hudMissing', { versions: hudVersionsLabel(profile.loader, tm('common.and')), forge: forge ? tm('editor.hudMissingForge') : '' }) : null
  }

  const jar = await bundledJar(gameVersion, forge)
  if (!jar) return tm('err.hudJarMissing', { version: gameVersion })

  await mkdir(join(gameDir, 'mods'), { recursive: true })
  await copyFile(jar, target)

  // Le mod 1.8.9 (Legacy Fabric ou Forge) n'a pas besoin de Fabric API
  if (forge || isLegacyFabric(gameVersion)) return null
  await ensureFabricApi(profile.id)
  return null
}

async function ensureFabricApi(profileId: string): Promise<void> {
  const installed = await listInstalled(profileId)
  if (!installed.some((i) => i.projectId === FABRIC_API || i.modrinthId === FABRIC_API)) await installContent(profileId, FABRIC_API, 'mod')
}

/**
 * LG-HUD ajouté à la main (lg-hud-0.1.0+26.2.jar) : le launcher le prend en charge. Le fichier est retiré, et sa propre
 * copie, toujours à jour, est mise au lancement. Un profil où le mod n'existe pas n'est pas touché.
 */
export async function adoptLgHud(profileId: string): Promise<void> {
  const profile = getProfile(profileId)
  const dir = join(gameDirOf(profileId), 'mods')
  if (profile.loader !== 'fabric' || !existsSync(dir)) return
  const manual = (await readdir(dir)).filter((f) => /^lg-hud-.*\.jar$/.test(f))
  if (manual.length === 0) return
  const gameVersion = await resolveVersionId(profile.versionId)
  if (!lgHudAvailable(profile.loader, gameVersion) || !(await findJar('lg-hud-', gameVersion, false))) return
  for (const f of manual) await rm(join(dir, f), { force: true })
  updateProfile(profileId, { lgHud: true })
}

/** Met LG-HUD (et Fabric API, dont il a besoin) dans le profil ou l'en retire ; il marche avec ou sans Aloria HUD */
export async function syncLgHud(profileId: string, gameVersion: string, gameDir: string): Promise<void> {
  await adoptLgHud(profileId)
  const profile = getProfile(profileId)
  const target = join(gameDir, 'mods', LG_JAR_NAME)
  const wanted = profile.lgHud === true && lgHudAvailable(profile.loader, gameVersion)
  const jar = wanted ? await findJar('lg-hud-', gameVersion, false) : null
  if (!jar) return rm(target, { force: true })
  await mkdir(join(gameDir, 'mods'), { recursive: true })
  await copyFile(jar, target)
  await ensureFabricApi(profile.id)
}

/** Les mods d'Aloria pour ce profil (onglet « Mods par Aloria » de la Bibliothèque) */
export async function aloriaMods(profileId: string): Promise<AloriaMod[]> {
  await adoptLgHud(profileId)
  const profile = getProfile(profileId)
  const gameVersion = await resolveVersionId(profile.versionId)
  const forge = profile.loader === 'forge'
  // aloria-hud-0.1.0+26.2.jar → 0.1.0
  const version = async (prefix: 'aloria-hud-' | 'lg-hud-', available: boolean) => {
    const jar = available ? await findJar(prefix, gameVersion, forge) : null
    return jar ? basename(jar).slice(prefix.length).split('+')[0] : null
  }
  const hud = hudAvailable(profile.loader, gameVersion)
  const lg = lgHudAvailable(profile.loader, gameVersion)
  return [
    {
      id: 'aloriaHud',
      title: 'Aloria HUD',
      version: await version('aloria-hud-', hud),
      available: hud,
      gameVersions: forge ? ALORIA_HUD_FORGE_VERSIONS : ALORIA_HUD_MC_VERSIONS,
      enabled: hudEnabled(profile)
    },
    { id: 'lgHud', title: 'LG-HUD', version: await version('lg-hud-', lg), available: lg, gameVersions: LG_HUD_MC_VERSIONS, enabled: profile.lgHud === true }
  ]
}

/** Réglages du HUD (modules, disposition, couleurs, écran Visuel) communs à tous les profils */
export const sharedHudConfig = join(sharedDir, 'aloria-hud.json')

/** Première fois : la config commune reprend celle du profil dont le HUD a été modifié le plus récemment */
async function newestHudConfig(): Promise<string | null> {
  if (!existsSync(paths.instances)) return null
  let best: { path: string; mtime: number } | null = null
  for (const id of await readdir(paths.instances)) {
    if (id.startsWith('selftest')) continue
    const path = join(paths.instances, id, 'config', 'aloria-hud.json')
    if (!existsSync(path)) continue
    const mtime = (await stat(path)).mtimeMs
    if (!best || mtime > best.mtime) best = { path, mtime }
  }
  return best?.path ?? null
}

/**
 * Arguments Java qui indiquent au mod où lire et enregistrer ses réglages : le fichier commun, pour que le HUD
 * soit le même dans tous les profils et toutes les versions. Les profils de test gardent leur propre fichier.
 */
export async function hudJvmArgs(profile: Profile): Promise<string[]> {
  if (!hudEnabled(profile) || profile.id.startsWith('selftest')) return []
  if (!existsSync(sharedHudConfig)) {
    const source = await newestHudConfig()
    if (source) {
      await mkdir(sharedDir, { recursive: true })
      await copyFile(source, sharedHudConfig)
    }
  }
  return [`-Daloriahud.config=${sharedHudConfig}`]
}
