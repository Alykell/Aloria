import { useCallback, useEffect, useState } from 'react'
import icon from '../../../../mod/src/main/resources/assets/aloriahud/icon.png'
import type { AloriaMod, Profile } from '../../../shared/types'
import { describeProfile } from '../hooks/useVersions'
import type { ProfilesState } from '../hooks/useProfiles'
import { t } from '../i18n'

interface Props {
  profile: Profile
  profiles: ProfilesState
  onError: (message: string) => void
}

/** Mods faits par Aloria : livrés avec le launcher, activés profil par profil et recopiés à chaque lancement */
export default function AloriaMods({ profile, profiles, onError }: Props) {
  const [mods, setMods] = useState<AloriaMod[]>([])
  const [busy, setBusy] = useState(false)

  const refresh = useCallback(async () => {
    const res = await window.aloria.library.aloriaMods(profile.id)
    if (res.ok) setMods(res.value)
    else onError(res.error)
  }, [profile.id, profile.loader, profile.versionId, onError])

  useEffect(() => {
    refresh()
  }, [refresh])

  const toggle = async (mod: AloriaMod) => {
    setBusy(true)
    const on = !mod.enabled
    // LG-HUD ne marche pas sans Aloria HUD : l'installer l'active aussi
    await profiles.update(profile.id, mod.id === 'aloriaHud' ? { aloriaHud: on } : on ? { lgHud: true, aloriaHud: true } : { lgHud: false })
    await refresh()
    setBusy(false)
  }

  const hudOff = mods.some((m) => m.id === 'aloriaHud' && !m.enabled)

  return (
    <>
      <small className="muted">{t('aloriaMods.intro')}</small>
      <div className="results">
        {mods.map((mod) => (
          <article key={mod.id} className="result">
            {mod.id === 'aloriaHud' ? <img src={icon} alt="" /> : <div className="result__noicon">🥚</div>}
            <div className="result__body">
              <div className="result__title">
                <strong>{mod.title}</strong> {mod.version && <span className="muted">{mod.version}</span>}
              </div>
              <p>{t(`aloriaMods.${mod.id}`)}</p>
              {!mod.available ? (
                <small className="warning">{t('aloriaMods.missing', { versions: mod.gameVersions.join(', '), profile: describeProfile(profile) })}</small>
              ) : mod.id === 'lgHud' && hudOff ? (
                <small className={mod.enabled ? 'warning' : 'muted'}>{t(mod.enabled ? 'aloriaMods.needsHud' : 'aloriaMods.addsHud')}</small>
              ) : (
                <div className="result__meta">
                  <span className="chip">{t('aloriaMods.auto')}</span>
                </div>
              )}
            </div>
            {(mod.available || (mod.id === 'lgHud' && mod.enabled)) && (
              <button className={mod.enabled ? 'secondary' : 'primary'} disabled={busy} onClick={() => toggle(mod)}>
                {t(mod.enabled ? 'aloriaMods.remove' : 'library.install')}
              </button>
            )}
          </article>
        ))}
      </div>
    </>
  )
}
