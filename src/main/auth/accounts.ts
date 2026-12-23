import { app, BrowserWindow, safeStorage } from 'electron'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { loginMicrosoft, refreshMicrosoft } from './microsoft'
import { authenticateMinecraft, tokenHasProfile } from './minecraft'
import type { PublicAccount } from '../../shared/types'
import { tm } from '../i18n'

interface StoredAccount extends PublicAccount {
  msRefreshToken: string
  mcAccessToken: string
  mcExpiresAt: number
  xuid?: string
}

interface Store {
  activeUuid: string | null
  accounts: StoredAccount[]
}

const storePath = () => join(app.getPath('userData'), 'accounts.dat')

// Les jetons sont chiffrés avec le coffre de Windows (DPAPI) quand il est disponible
function load(): Store {
  const empty: Store = { activeUuid: null, accounts: [] }
  if (!existsSync(storePath())) return empty
  try {
    const raw = readFileSync(storePath())
    const text = safeStorage.isEncryptionAvailable() ? safeStorage.decryptString(raw) : raw.toString('utf8')
    return JSON.parse(text) as Store
  } catch {
    return empty
  }
}

function save(store: Store): void {
  const text = JSON.stringify(store)
  const data = safeStorage.isEncryptionAvailable() ? safeStorage.encryptString(text) : Buffer.from(text, 'utf8')
  writeFileSync(storePath(), data)
}

const toPublic = ({ uuid, name }: StoredAccount): PublicAccount => ({ uuid, name })

export function listAccounts(): { active: string | null; accounts: PublicAccount[] } {
  const store = load()
  return { active: store.activeUuid, accounts: store.accounts.map(toPublic) }
}

export async function addAccount(parent: BrowserWindow | null): Promise<PublicAccount> {
  const ms = await loginMicrosoft(parent)
  const mc = await authenticateMinecraft(ms.accessToken)
  const account: StoredAccount = {
    uuid: mc.uuid,
    name: mc.name,
    msRefreshToken: ms.refreshToken,
    mcAccessToken: mc.accessToken,
    mcExpiresAt: mc.expiresAt,
    xuid: mc.xuid
  }
  const store = load()
  store.accounts = [...store.accounts.filter((a) => a.uuid !== account.uuid), account]
  store.activeUuid = account.uuid
  save(store)
  return toPublic(account)
}

export function selectAccount(uuid: string): void {
  const store = load()
  if (store.accounts.some((a) => a.uuid === uuid)) {
    store.activeUuid = uuid
    save(store)
  }
}

export function removeAccount(uuid: string): void {
  const store = load()
  store.accounts = store.accounts.filter((a) => a.uuid !== uuid)
  if (store.activeUuid === uuid) store.activeUuid = store.accounts[0]?.uuid ?? null
  save(store)
}

/** Renouvellements en cours : une seule demande à la fois par compte (lancement du jeu, cosmétiques, skin) */
const refreshing = new Map<string, Promise<StoredAccount>>()

function refreshAccount(account: StoredAccount): Promise<StoredAccount> {
  const pending = refreshing.get(account.uuid)
  if (pending) return pending
  const task = (async () => {
    const ms = await refreshMicrosoft(account.msRefreshToken)
    const mc = await authenticateMinecraft(ms.accessToken)
    const fresh: StoredAccount = {
      ...account,
      name: mc.name,
      msRefreshToken: ms.refreshToken ?? account.msRefreshToken,
      mcAccessToken: mc.accessToken,
      mcExpiresAt: mc.expiresAt,
      xuid: mc.xuid
    }
    // Relu avant d'écrire : le compte actif ou la liste ont pu changer pendant la demande
    const store = load()
    store.accounts = store.accounts.map((a) => (a.uuid === fresh.uuid ? fresh : a))
    save(store)
    return fresh
  })().finally(() => refreshing.delete(account.uuid))
  refreshing.set(account.uuid, task)
  return task
}

const MIN_VALIDITY = 5 * 60_000
/** Attente maximale du renouvellement quand le jeton actuel peut encore servir */
const REFRESH_TIMEOUT = 15_000

/**
 * Renvoie un jeton Minecraft valide pour le compte, en le rafraîchissant si besoin.
 * `minValidity` : durée de validité voulue. Au lancement du jeu, presque toute la durée d'un jeton (24 h) : le jeu garde
 * le même jusqu'à sa fermeture, et les serveurs répondent « Session non valide » dès qu'il expire.
 */
export async function getValidSession(
  uuid: string,
  minValidity = MIN_VALIDITY
): Promise<{ uuid: string; name: string; accessToken: string; xuid: string }> {
  let account = load().accounts.find((a) => a.uuid === uuid)
  if (!account) throw new Error(tm('err.accountMissing'))

  const remaining = account.mcExpiresAt - Date.now()
  // Jeton sans profil : émis trop tôt pour un compte neuf
  const usable = remaining >= MIN_VALIDITY && tokenHasProfile(account.mcAccessToken)
  if (!usable) {
    account = await refreshAccount(account)
  } else if (remaining < minValidity) {
    // Renouvelé en avance : si Microsoft ne répond pas, le jeton actuel marche encore
    let timer: NodeJS.Timeout | undefined
    const timeout = new Promise<never>((_, reject) => {
      timer = setTimeout(() => reject(new Error('délai dépassé')), REFRESH_TIMEOUT)
    })
    try {
      account = await Promise.race([refreshAccount(account), timeout])
    } catch (err) {
      console.warn('[compte] renouvellement en avance impossible, jeton actuel gardé :', err instanceof Error ? err.message : err)
    } finally {
      clearTimeout(timer)
    }
  }
  return { uuid: account.uuid, name: account.name, accessToken: account.mcAccessToken, xuid: account.xuid ?? '0' }
}
