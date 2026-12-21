/**
 * Statistiques privées d'Aloria (page /stats, réservée à Alykell : secret STATS_PASSWORD).
 * Rien n'est public ; ce qui est gardé est décrit dans site/confidentialite.html (à tenir à jour avec ce fichier).
 * Le détail par joueur et par jour (`daily`) est effacé après DAILY_KEPT_DAYS jours ; les totaux par jour (`days`) et par
 * heure de la semaine (`rhythm`) ne désignent personne.
 */

import page from './stats.html'

export interface StatsEnv {
  DB: D1Database
  SESSION_SECRET: string
  STATS_PASSWORD: string
}

const COOKIE = '__Host-aloria-stats'
const LOGIN_DAYS = 30
/** À garder égal à la durée annoncée dans la page de confidentialité */
const DAILY_KEPT_DAYS = 90
/** Sans battement depuis ce temps (s), le joueur n'est plus en jeu */
const ONLINE_GAP = 150

const enc = new TextEncoder()
const hex = (b: ArrayBuffer) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('')

/** Le mot de passe fait partie de la clé : le changer déconnecte partout */
async function mac(env: StatsEnv, text: string): Promise<string> {
  const key = await crypto.subtle.importKey('raw', enc.encode(`stats|${env.SESSION_SECRET}|${env.STATS_PASSWORD}`), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return hex(await crypto.subtle.sign('HMAC', key, enc.encode(text)))
}

/** Comparaison par empreintes : sa durée ne renseigne pas sur le texte attendu */
async function same(env: StatsEnv, a: string, b: string): Promise<boolean> {
  return (await mac(env, `cmp|${a}`)) === (await mac(env, `cmp|${b}`))
}

async function loggedIn(env: StatsEnv, request: Request): Promise<boolean> {
  const cookie = (request.headers.get('cookie') ?? '').split(/;\s*/).find((c) => c.startsWith(`${COOKIE}=`))
  const [exp, signature] = (cookie?.slice(COOKIE.length + 1) ?? '').split('.')
  return !!exp && !!signature && Number(exp) > Date.now() && (await same(env, signature, await mac(env, `login|${exp}`)))
}

const setCookie = (value: string, maxAge: number) => `${COOKIE}=${value}; Path=/; Max-Age=${maxAge}; HttpOnly; Secure; SameSite=Strict`
const privateHeaders = { 'cache-control': 'no-store', 'x-robots-tag': 'noindex, nofollow', 'referrer-policy': 'no-referrer', 'x-content-type-options': 'nosniff' }
const reply = (data: unknown, status = 200, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(data), { status, headers: { 'content-type': 'application/json', ...privateHeaders, ...headers } })

// ---------------------------------------------------------------- relevés

const PARIS = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Europe/Paris', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', hourCycle: 'h23'
})
/** Jour (AAAA-MM-JJ), heure et jour de la semaine (0 = lundi) à Paris */
export function parisTime(ms: number): { day: string; hour: number; weekday: number } {
  const p = Object.fromEntries(PARIS.formatToParts(ms).map((x) => [x.type, x.value]))
  const day = `${p.year}-${p.month}-${p.day}`
  return { day, hour: Number(p.hour), weekday: (new Date(`${day}T12:00:00Z`).getUTCDay() + 6) % 7 }
}

interface Versions {
  app: string
  os: string
  game: string
  loader: string
}

/** Versions envoyées par le launcher (0.3.3 et plus) ; null si absentes ou bizarres */
export function readVersions(body: unknown): Versions | null {
  const v = (body ?? {}) as Partial<Record<keyof Versions, unknown>>
  const ok = (x: unknown, re: RegExp): x is string => typeof x === 'string' && re.test(x)
  if (!ok(v.app, /^\d{1,3}(\.\d{1,3}){2}$/) || !ok(v.os, /^(win32|linux|darwin)$/)) return null
  if (!ok(v.game, /^[\w.+-]{1,32}$/) || !ok(v.loader, /^(vanilla|fabric|forge|neoforge)$/)) return null
  return { app: v.app, os: v.os, game: v.game, loader: v.loader }
}

/** À chaque battement compté : temps du jour, joueurs différents, record de joueurs en même temps, heure de la semaine, versions */
export async function recordBeat(env: StatsEnv, uuid: string, seconds: number, now: number, versions: Versions | null): Promise<void> {
  const { day, hour, weekday } = parisTime(now * 1000)
  await env.DB.batch([
    env.DB.prepare('INSERT INTO daily (day, uuid, seconds) VALUES (?1, ?2, ?3) ON CONFLICT (day, uuid) DO UPDATE SET seconds = seconds + ?3').bind(day, uuid, seconds),
    env.DB.prepare(
      `INSERT INTO days (day, seconds, players, peak)
       VALUES (?1, ?2, (SELECT COUNT(*) FROM daily WHERE day = ?1), (SELECT COUNT(*) FROM players WHERE last_beat >= ?3))
       ON CONFLICT (day) DO UPDATE SET seconds = days.seconds + excluded.seconds, players = excluded.players, peak = MAX(days.peak, excluded.peak)`
    ).bind(day, seconds, now - ONLINE_GAP),
    env.DB.prepare('INSERT INTO rhythm (weekday, hour, seconds) VALUES (?1, ?2, ?3) ON CONFLICT (weekday, hour) DO UPDATE SET seconds = seconds + ?3').bind(weekday, hour, seconds),
    ...(versions
      ? [
          env.DB.prepare('UPDATE players SET app = ?, os = ?, game = ?, loader = ? WHERE uuid = ?').bind(versions.app, versions.os, versions.game, versions.loader, uuid),
          env.DB.prepare('INSERT INTO played (game, loader, seconds) VALUES (?1, ?2, ?3) ON CONFLICT (game, loader) DO UPDATE SET seconds = seconds + ?3')
            .bind(versions.game, versions.loader, seconds)
        ]
      : [])
  ])
}

/** Tâche quotidienne : détail par joueur trop ancien effacé */
export async function expireDaily(env: StatsEnv): Promise<void> {
  await env.DB.prepare('DELETE FROM daily WHERE day < ?').bind(parisTime(Date.now() - DAILY_KEPT_DAYS * 86_400_000).day).run()
}

// ---------------------------------------------------------------- page

async function data(env: StatsEnv, cosmetics: { id: string; slot: string; name: string }[]) {
  const now = Math.floor(Date.now() / 1000)
  const week = parisTime(Date.now() - 6 * 86_400_000).day
  const [players, owned, days, rhythm, addresses, played] = await env.DB.batch([
    env.DB.prepare(
      `SELECT p.uuid, p.name, p.play_seconds, p.last_beat, p.cape, p.hat, p.first_seen, p.app, p.os, p.game, p.loader,
              COALESCE((SELECT SUM(seconds) FROM daily d WHERE d.uuid = p.uuid AND d.day >= ?), 0) AS week_seconds
       FROM players p ORDER BY p.play_seconds DESC`
    ).bind(week),
    env.DB.prepare('SELECT cosmetic, COUNT(*) AS n FROM owned GROUP BY cosmetic'),
    env.DB.prepare('SELECT day, seconds, players, peak FROM days ORDER BY day DESC LIMIT 400'),
    env.DB.prepare('SELECT weekday, hour, seconds FROM rhythm'),
    env.DB.prepare('SELECT a.name, a.created_at, a.updated_at, a.target IS NOT NULL AS used, p.name AS owner FROM addresses a LEFT JOIN players p ON p.uuid = a.uuid ORDER BY a.updated_at DESC'),
    env.DB.prepare('SELECT game, loader, seconds FROM played ORDER BY seconds DESC')
  ])
  return {
    now, today: parisTime(Date.now()).day, onlineGap: ONLINE_GAP, cosmetics,
    players: players.results, owned: owned.results, days: days.results.reverse(), rhythm: rhythm.results, addresses: addresses.results, played: played.results
  }
}

/** Routes /stats… ; null = pas une page de statistiques */
export async function statsRoute(request: Request, env: StatsEnv, cosmetics: { id: string; slot: string; name: string }[]): Promise<Response | null> {
  const url = new URL(request.url)
  const route = `${request.method} ${url.pathname}`
  if (url.pathname !== '/stats' && !url.pathname.startsWith('/stats/')) return null
  // Secret absent : tout reste fermé
  if (!env.STATS_PASSWORD) return reply({ error: 'non configuré' }, 503)

  // La page ne contient aucune donnée : elle affiche la connexion tant que /stats/data refuse
  if (route === 'GET /stats') {
    const nonce = hex(crypto.getRandomValues(new Uint8Array(16)).buffer as ArrayBuffer)
    return new Response(page.replaceAll('__NONCE__', nonce), {
      headers: {
        'content-type': 'text/html; charset=utf-8',
        ...privateHeaders,
        'content-security-policy': [
          "default-src 'none'", `script-src 'nonce-${nonce}'`, "style-src 'unsafe-inline' https://fonts.googleapis.com", 'font-src https://fonts.gstatic.com',
          'img-src https://alykell.github.io https://mc-heads.net', "connect-src 'self' https://api.github.com", "form-action 'self'", "base-uri 'none'", "frame-ancestors 'none'"
        ].join('; ')
      }
    })
  }
  if (route === 'POST /stats/login') {
    const { password } = (await request.json().catch(() => ({}))) as { password?: string }
    if (typeof password !== 'string' || !(await same(env, password, env.STATS_PASSWORD))) return reply({ error: 'mot de passe incorrect' }, 401)
    const exp = String(Date.now() + LOGIN_DAYS * 86_400_000)
    return reply({ ok: true }, 200, { 'set-cookie': setCookie(`${exp}.${await mac(env, `login|${exp}`)}`, LOGIN_DAYS * 86_400) })
  }
  if (route === 'POST /stats/logout') return reply({ ok: true }, 200, { 'set-cookie': setCookie('', 0) })
  if (!(await loggedIn(env, request))) return reply({ error: 'connexion nécessaire' }, 401)
  if (route === 'GET /stats/data') return reply(await data(env, cosmetics))
  return reply({ error: 'route inconnue' }, 404)
}
