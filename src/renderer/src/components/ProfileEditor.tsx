import { useEffect, useState } from 'react'
import { useVersions } from '../hooks/useVersions'
import { e4mcSupported, friendsUsable, hudAvailable, hudVersionsLabel } from '../../../shared/aloriaHud'
import { forgeSupported, neoforgeSupported, prefersForge } from '../../../shared/loaders'
import type { Loader, LoaderVersion, ModpackVersion, Profile, ProfileInput, SettingsPreset } from '../../../shared/types'
import ModpackDialog, { type ModpackTarget } from './ModpackDialog'
import Select from './Select'
import WorldBackupsDialog from './WorldBackupsDialog'
import { gb, presetName, t } from '../i18n'

const ICONS = ['🏝️', '🌊', '🐚', '⚓', '🐬', '🐠', '🦀', '🌴', '⛵', '🏰', '⚔️', '🧪', '🌙', '🔥', '💎', '🌸']

interface Props {
  /** Profil à modifier, ou null pour en créer un */
  profile: Profile | null
  showSnapshots: boolean
  defaultRamMb: number
  maxRamMb: number
  onSave: (input: ProfileInput) => Promise<void>
  onDelete?: (deleteFiles: boolean) => Promise<void>
  /** Modpack du profil mis à jour (version du jeu, chargeur et mods changés) */
  onModpackUpdated?: (profile: Profile) => void
  onClose: () => void
}

const LOADER_LABELS: Record<Loader, string> = { fabric: 'Fabric', forge: 'Forge', neoforge: 'NeoForge', vanilla: 'Vanilla' }

const EMPTY: ProfileInput = {
  name: '',
  icon: '🌊',
  versionId: 'latest-release',
  loader: 'fabric',
  loaderVersion: null,
  ramMb: null
}

export default function ProfileEditor({ profile, showSnapshots, defaultRamMb, maxRamMb, onSave, onDelete, onModpackUpdated, onClose }: Props) {
  const [form, setForm] = useState<ProfileInput>(profile ?? EMPTY)
  const [loaders, setLoaders] = useState<LoaderVersion[] | null>(null)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [presets, setPresets] = useState<SettingsPreset[]>([])
  useEffect(() => {
    window.aloria.presets.list().then(setPresets)
  }, [])
  const [saving, setSaving] = useState(false)
  // Export en zip : options, puis chemin du fichier créé
  const [exportOpen, setExportOpen] = useState(false)
  const [exportOptions, setExportOptions] = useState({ worlds: false, screenshots: false })
  const [exporting, setExporting] = useState(false)
  const [exported, setExported] = useState<string | null>(null)
  const [exportError, setExportError] = useState<string | null>(null)
  const runExport = async () => {
    if (!profile) return
    setExporting(true)
    setExportError(null)
    const res = await window.aloria.profiles.exportZip(profile.id, exportOptions)
    setExporting(false)
    if (!res.ok) setExportError(res.error)
    else if (res.value) setExported(res.value)
  }
  // Modpack d'origine : nouvelle version publiée (undefined = recherche en cours), fenêtre de mise à jour
  const [modpack, setModpack] = useState(profile?.modpack)
  const [modpackNew, setModpackNew] = useState<ModpackVersion | null | undefined>(undefined)
  const [modpackTarget, setModpackTarget] = useState<ModpackTarget | null>(null)
  const [backupsOpen, setBackupsOpen] = useState(false)
  useEffect(() => {
    if (!profile?.modpack?.projectId) return
    window.aloria.modpacks.checkUpdate(profile.id).then((res) => setModpackNew(res.ok ? res.value : null))
  }, [profile?.id])
  const updateFromFile = async () => {
    const file = await window.aloria.modpacks.pickFile()
    if (file) setModpackTarget({ file })
  }
  const modpackUpdated = (updated: Profile) => {
    // Le formulaire suit, sinon « Enregistrer » remettrait l'ancienne version du jeu
    set({ versionId: updated.versionId, loader: updated.loader, loaderVersion: updated.loaderVersion, modpack: updated.modpack })
    setModpack(updated.modpack)
    setModpackNew(null)
    onModpackUpdated?.(updated)
  }
  const { versions, latestRelease, latestSnapshot } = useVersions(showSnapshots || form.versionId.includes('snapshot'))

  const set = (patch: Partial<ProfileInput>) => setForm((f) => ({ ...f, ...patch }))

  const gameVersion =
    form.versionId === 'latest-release' ? latestRelease : form.versionId === 'latest-snapshot' ? latestSnapshot : form.versionId

  // Nouveau profil : le chargeur suit la version (Forge avant Sodium et Iris, Fabric après), tant qu'on n'en a pas choisi un
  const [loaderChosen, setLoaderChosen] = useState(!!profile)
  const forgeAvailable = !!gameVersion && forgeSupported(gameVersion)
  useEffect(() => {
    if (loaderChosen || !gameVersion) return
    set({ loader: prefersForge(gameVersion) ? 'forge' : 'fabric', loaderVersion: null })
  }, [gameVersion, loaderChosen])
  const chooseLoader = (loader: Loader) => {
    setLoaderChosen(true)
    set({ loader, loaderVersion: null })
  }
  // Forge passe en premier pour les anciennes versions (OptiFine), Fabric ensuite ; NeoForge à partir de la 1.20.2
  const neoforgeAvailable = !!gameVersion && neoforgeSupported(gameVersion)
  const loaderOrder: Loader[] = (
    gameVersion && prefersForge(gameVersion)
      ? ['forge', 'fabric', 'vanilla']
      : ['fabric', ...(neoforgeAvailable || form.loader === 'neoforge' ? ['neoforge' as const] : []), ...(forgeAvailable || form.loader === 'forge' ? ['forge' as const] : []), 'vanilla']
  ) as Loader[]

  // Versions du chargeur disponibles pour la version du jeu choisie
  useEffect(() => {
    if (form.loader === 'vanilla' || !gameVersion) return
    setLoaders(null)
    const list =
      form.loader === 'forge'
        ? window.aloria.game.forgeLoaders(gameVersion)
        : form.loader === 'neoforge'
          ? window.aloria.game.neoforgeLoaders(gameVersion)
          : window.aloria.game.fabricLoaders(gameVersion)
    // Une réponse arrivée après un changement de chargeur ou de version est ignorée (sinon Fabric écrasait Forge)
    let current = true
    list.then((res) => current && setLoaders(res.ok ? res.value : []))
    return () => {
      current = false
    }
  }, [form.loader, gameVersion])

  const loaderName = LOADER_LABELS[form.loader]
  const loaderUnavailable = form.loader !== 'vanilla' && loaders !== null && loaders.length === 0
  const canSave = form.name.trim().length > 0 && !loaderUnavailable && !saving

  const save = async () => {
    setSaving(true)
    await onSave({ ...form, name: form.name.trim() })
    setSaving(false)
  }

  return (
    <div className="overlay" onClick={onClose}>
      <div className="dialog editor" onClick={(e) => e.stopPropagation()}>
        <h3>{profile ? t('editor.editTitle') : t('profiles.new')}</h3>

        <div className="field">
          <span>{t('editor.icon')}</span>
          <div className="icon-picker">
            {ICONS.map((icon) => (
              <button key={icon} className={form.icon === icon ? 'active' : ''} onClick={() => set({ icon })}>
                {icon}
              </button>
            ))}
          </div>
        </div>

        {profile && modpack && (
          <div className="export-box">
            <strong>📦 {t('editor.modpack')}</strong>
            <span>
              {t('editor.modpackInfo', { name: modpack.name, version: modpack.versionNumber })}
              {modpack.projectId && (
                <small className="muted">
                  {' · '}
                  {modpackNew === undefined
                    ? t('editor.modpackChecking')
                    : modpackNew
                      ? t('editor.modpackNew', { version: modpackNew.versionNumber })
                      : t('editor.modpackUpToDate')}
                </small>
              )}
            </span>
            <div className="export-box__actions">
              {modpack.projectId ? (
                <button
                  className={modpackNew ? 'primary' : 'secondary'}
                  onClick={() => setModpackTarget({ projectId: modpack.projectId!, title: modpack.name, iconUrl: null })}
                >
                  {t(modpackNew ? 'editor.modpackUpdate' : 'editor.modpackVersions')}
                </button>
              ) : (
                <button className="secondary" onClick={updateFromFile}>
                  {t('editor.modpackFromFile')}
                </button>
              )}
            </div>
          </div>
        )}
        {profile && modpackTarget && (
          <ModpackDialog
            target={modpackTarget}
            update={{ ...profile, ...form, modpack }}
            preferredVersionId={modpackNew?.id}
            onClose={() => setModpackTarget(null)}
            onInstalled={modpackUpdated}
          />
        )}

        <label className="field">
          <span>{t('editor.name')}</span>
          <input
            autoFocus
            value={form.name}
            maxLength={32}
            placeholder={t('editor.namePlaceholder')}
            onChange={(e) => set({ name: e.target.value })}
          />
        </label>

        <div className="field">
          <span>{t('editor.version')}</span>
          <Select
            name="game-version"
            value={form.versionId}
            onChange={(v) => set({ versionId: v, loaderVersion: null })}
            options={[
              { value: 'latest-release', label: `${t('profiles.latestRelease')}${latestRelease ? ` (${latestRelease})` : ''}` },
              ...(showSnapshots ? [{ value: 'latest-snapshot', label: `${t('profiles.latestSnapshot')}${latestSnapshot ? ` (${latestSnapshot})` : ''}` }] : []),
              ...versions.map((v) => ({ value: v.id, label: `${v.id}${v.type === 'snapshot' ? t('editor.snapshotTag') : ''}` }))
            ]}
          />
        </div>

        <div className="field">
          <span>{t('editor.mods')}</span>
          <div className="segmented">
            {loaderOrder.map((l) => (
              <button key={l} className={form.loader === l ? 'active' : ''} onClick={() => chooseLoader(l)}>
                {LOADER_LABELS[l]}
              </button>
            ))}
          </div>
        </div>

        {(form.loader === 'fabric' || form.loader === 'forge') && (
          <label className="toggle-line hud-toggle">
            <input
              type="checkbox"
              checked={form.aloriaHud !== false}
              onChange={(ev) => set({ aloriaHud: ev.target.checked })}
            />
            <span>
              ✦ Aloria HUD <small className="muted">{t('editor.hudHint')}</small>
            </span>
          </label>
        )}

        {(form.loader === 'fabric' || form.loader === 'forge') && form.aloriaHud !== false && gameVersion && !hudAvailable(form.loader, gameVersion) && (
          <small className="warning">
            {t('editor.hudMissing', {
              versions: hudVersionsLabel(form.loader, t('common.and')),
              forge: form.loader === 'forge' ? t('editor.hudMissingForge') : '',
              version: gameVersion
            })}
          </small>
        )}

        {form.lgHud && form.aloriaHud === false && <small className="warning">{t('aloriaMods.needsHud')}</small>}

        {gameVersion && e4mcSupported(form.loader, gameVersion) && (
          <label className="toggle-line">
            <input
              type="checkbox"
              disabled={!friendsUsable(form, gameVersion)}
              checked={form.playWithFriends === true && friendsUsable(form, gameVersion)}
              onChange={(ev) => set({ playWithFriends: ev.target.checked })}
            />
            <span>
              {t('editor.friends')} <small className="muted">{t('editor.friendsHint')}</small>
            </span>
          </label>
        )}

        {form.loader === 'forge' && (
          <small className="muted">
            {t('editor.forgeHint')}{' '}
            <a href="https://www.patreon.com/LexManos/" target="_blank" rel="noreferrer">
              {t('editor.forgeSupport')}
            </a>
            .
          </small>
        )}

        {form.loader !== 'vanilla' && (
          <div className="field">
            <span>{t('editor.loaderVersion', { loader: loaderName })}</span>
            {loaders === null ? (
              <small className="muted">{t('common.loading')}</small>
            ) : loaderUnavailable ? (
              <small className="warning">
                {t('editor.loaderUnavailable', {
                  loader: loaderName,
                  version: gameVersion ?? '',
                  forge: form.loader === 'forge' ? t('editor.loaderUnavailableForge') : ''
                })}
              </small>
            ) : (
              <Select
                value={form.loaderVersion ?? ''}
                onChange={(v) => set({ loaderVersion: v || null })}
                options={[
                  {
                    value: '',
                    label: t(form.loader === 'forge' ? 'editor.recommended' : 'editor.latestStable', {
                      version: (() => {
                        const l = loaders.find((x) => x.stable) ?? loaders[0]
                        return l.label ?? l.version
                      })()
                    })
                  },
                  ...loaders.map((l) => ({
                    value: l.version,
                    label: `${l.label ?? l.version}${form.loader === 'forge' ? (l.stable ? t('editor.recommendedTag') : '') : l.stable ? '' : t('editor.betaTag')}`
                  }))
                ]}
              />
            )}
          </div>
        )}

        <div className="field">
          <label className="toggle-line">
            <input
              type="checkbox"
              checked={form.ramMb !== null}
              onChange={(e) => set({ ramMb: e.target.checked ? defaultRamMb : null })}
            />
            <span>
              {t('editor.customRam')}
              {form.ramMb === null ? t('editor.customRamDefault', { ram: gb(defaultRamMb) }) : ''}
            </span>
          </label>
          {form.ramMb !== null && (
            <div className="slider-line">
              <input
                type="range"
                className="slider"
                min={1024}
                max={maxRamMb}
                step={512}
                value={Math.min(form.ramMb, maxRamMb)}
                onChange={(e) => set({ ramMb: Number(e.target.value) })}
              />
              <strong>{gb(form.ramMb)}</strong>
            </div>
          )}
        </div>

        <div className="field">
          <span>{t('editor.gameSettings')}</span>
          <Select
            value={form.settingsPreset === null ? '' : (form.settingsPreset ?? 'main')}
            onChange={(v) => set({ settingsPreset: v === '' ? null : v })}
            options={[...presets.map((p) => ({ value: p.id, label: presetName(p) })), { value: '', label: t('editor.ownSettings') }]}
          />
        </div>

        <label className="toggle-line">
          <input type="checkbox" checked={form.shareServers !== false} onChange={(e) => set({ shareServers: e.target.checked })} />
          <span>
            {t('editor.sharedServers')} <small className="muted">{t('editor.sharedServersHint')}</small>
          </span>
        </label>

        {profile && (
          <button className="secondary editor__backups" onClick={() => setBackupsOpen(true)}>
            💾 {t('editor.worldBackups')}
          </button>
        )}
        {profile && backupsOpen && <WorldBackupsDialog profileId={profile.id} onClose={() => setBackupsOpen(false)} />}

        {profile && exportOpen && (
          <div className="export-box">
            <strong>{t('editor.exportTitle')}</strong>
            <small className="muted">{t('editor.exportHint')}</small>
            <label className="toggle-line">
              <input
                type="checkbox"
                checked={exportOptions.worlds}
                onChange={(e) => setExportOptions((o) => ({ ...o, worlds: e.target.checked }))}
              />
              <span>{t('editor.exportWorlds')}</span>
            </label>
            <label className="toggle-line">
              <input
                type="checkbox"
                checked={exportOptions.screenshots}
                onChange={(e) => setExportOptions((o) => ({ ...o, screenshots: e.target.checked }))}
              />
              <span>{t('editor.exportScreenshots')}</span>
            </label>
            {exportError && <small className="modpack__warning">⚠️ {exportError}</small>}
            <div className="export-box__actions">
              {exported && (
                <>
                  <span className="modpack__done">{t('editor.exported')}</span>
                  <button className="secondary" onClick={() => window.aloria.profiles.showFile(exported)}>
                    {t('editor.showFile')}
                  </button>
                </>
              )}
              <button className="primary" disabled={exporting} onClick={runExport}>
                {exporting ? t('editor.exporting') : t('editor.exportGo')}
              </button>
            </div>
          </div>
        )}

        <div className="dialog__actions">
          {profile && onDelete && (
            <div className="dialog__danger">
              {confirmDelete ? (
                <>
                  <button className="danger-btn" onClick={() => onDelete(true)}>
                    {t('editor.deleteWithFiles')}
                  </button>
                  <button className="secondary" onClick={() => onDelete(false)}>
                    {t('editor.keepFiles')}
                  </button>
                </>
              ) : (
                <button className="link-danger" onClick={() => setConfirmDelete(true)}>
                  {t('editor.deleteProfile')}
                </button>
              )}
            </div>
          )}
          {profile && (
            <button className="secondary" onClick={() => window.aloria.profiles.openFolder(profile.id)}>
              {t('common.openFolder')}
            </button>
          )}
          {profile && !exportOpen && (
            <button className="secondary" onClick={() => setExportOpen(true)}>
              {t('editor.export')}
            </button>
          )}
          <button className="secondary" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button className="primary" disabled={!canSave} onClick={save}>
            {profile ? t('common.save') : t('common.create')}
          </button>
        </div>
        {confirmDelete && (
          <small className="muted">
            {t('editor.deleteHint')}
          </small>
        )}
      </div>
    </div>
  )
}
