// Textures des menus d'Aloria HUD : node scripts/hud-textures.mjs
//  - ui.png : coins lisses, contours, halos et icônes en blanc (teintés en jeu), à 4 pixels par pixel d'interface ;
//    sa disposition est écrite dans UiAtlas.java
//  - beach.png : plage de nuit déjà floutée, avec son voile (à partir de beach-night.svg, rendue par Edge)
import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { deflateSync } from 'node:zlib'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const OUT = join(root, 'mod/src/main/resources/assets/aloriahud/textures/ui')
const JAVA = join(root, 'mod/src/main/java/fr/alykell/aloria/hud/UiAtlas.java')
mkdirSync(OUT, { recursive: true })

const SCALE = 4
const SIZE = 512
const px = new Uint8Array(SIZE * SIZE * 4).fill(255)
for (let i = 3; i < px.length; i += 4) px[i] = 0

// ---------------------------------------------------------------- PNG

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
  return c >>> 0
})
const crc32 = (buf) => {
  let c = 0xffffffff
  for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8)
  return (c ^ 0xffffffff) >>> 0
}
function png(w, h, data) {
  const chunk = (type, body) => {
    const len = Buffer.alloc(4)
    len.writeUInt32BE(body.length)
    const all = Buffer.concat([Buffer.from(type), body])
    const crc = Buffer.alloc(4)
    crc.writeUInt32BE(crc32(all))
    return Buffer.concat([len, all, crc])
  }
  const head = Buffer.alloc(13)
  head.writeUInt32BE(w, 0)
  head.writeUInt32BE(h, 4)
  head[8] = 8
  head[9] = 6
  const rows = Buffer.alloc(h * (w * 4 + 1))
  for (let y = 0; y < h; y++) Buffer.from(data.buffer, data.byteOffset + y * w * 4, w * 4).copy(rows, y * (w * 4 + 1) + 1)
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', head), chunk('IDAT', deflateSync(rows, { level: 9 })), chunk('IEND', Buffer.alloc(0))])
}

// ---------------------------------------------------------------- planche : rangement en étagères

let shelfX = 1
let shelfY = 1
let shelfH = 0
/** Réserve une case (en texels) ; un texel vide sépare les cases */
function cell(w, h) {
  if (shelfX + w + 1 > SIZE) {
    shelfX = 1
    shelfY += shelfH + 1
    shelfH = 0
  }
  if (shelfY + h + 1 > SIZE) throw new Error('Planche pleine')
  const at = [shelfX, shelfY]
  shelfX += w + 1
  shelfH = Math.max(shelfH, h)
  return at
}
/** Remplit une case : `alpha(x, y)` en pixels d'interface, moyennée sur 8 × 8 points par texel */
function paint([cx, cy], w, h, alpha) {
  const N = 8
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      let a = 0
      for (let j = 0; j < N; j++) for (let i = 0; i < N; i++) a += alpha((x + (i + 0.5) / N) / SCALE, (y + (j + 0.5) / N) / SCALE)
      px[((cy + y) * SIZE + cx + x) * 4 + 3] = Math.round((a / N / N) * 255)
    }
  }
}

/** Distance signée au bord d'un carré arrondi de côté s et de rayon r (négative dedans) */
const roundDist = (x, y, s, r) => {
  const dx = Math.abs(x - s / 2) - (s / 2 - r)
  const dy = Math.abs(y - s / 2) - (s / 2 - r)
  return Math.hypot(Math.max(dx, 0), Math.max(dy, 0)) + Math.min(Math.max(dx, dy), 0) - r
}

const RADII = [1.5, 2, 3, 4, 4.5, 5, 6, 7, 8, 9, 12]
const fills = []
const rings = { 0.5: [], 1: [] }
for (const r of RADII) {
  const s = 2 * r + 2
  const n = Math.round(s * SCALE)
  const at = cell(n, n)
  paint(at, n, n, (x, y) => (roundDist(x, y, s, r) <= 0 ? 1 : 0))
  fills.push([r, at])
  for (const t of [0.5, 1]) {
    const ringAt = cell(n, n)
    paint(ringAt, n, n, (x, y) => {
      const d = roundDist(x, y, s, r)
      return d <= 0 && d > -t ? 1 : 0
    })
    rings[t].push([r, ringAt])
  }
}

// Halo des boutons principaux survolés : pilule de rayon 9 floutée sur 6 px
const GLOW = 6
const glowSize = (2 * 9 + 2 + 2 * GLOW) * SCALE
const glowAt = cell(glowSize, glowSize)
{
  const s = 20
  for (let y = 0; y < glowSize; y++) {
    for (let x = 0; x < glowSize; x++) {
      const d = roundDist((x + 0.5) / SCALE - GLOW, (y + 0.5) / SCALE - GLOW, s, 9)
      const t = Math.min(1, Math.max(0, (GLOW - d) / (2 * GLOW)))
      px[((glowAt[1] + y) * SIZE + glowAt[0] + x) * 4 + 3] = Math.round(t * t * (3 - 2 * t) * 255)
    }
  }
}

// ---------------------------------------------------------------- icônes (traits arrondis, centre en 0,0)

const seg = (x, y, [x0, y0, x1, y1]) => {
  const dx = x1 - x0
  const dy = y1 - y0
  const len = dx * dx + dy * dy
  const t = len === 0 ? 0 : Math.min(1, Math.max(0, ((x - x0) * dx + (y - y0) * dy) / len))
  return Math.hypot(x - x0 - t * dx, y - y0 - t * dy)
}
const line = (...points) => points.slice(1).map((p, i) => [...points[i], ...p])
const closed = (...points) => line(...points, points[0])
const curve = (f, n = 24) => line(...Array.from({ length: n + 1 }, (_, i) => f(i / n)))
const circle = (cx, cy, r) => curve((t) => [cx + r * Math.cos(t * 2 * Math.PI), cy + r * Math.sin(t * 2 * Math.PI)], 32)
const quad = (a, b, c) => curve((t) => [0, 1].map((k) => (1 - t) ** 2 * a[k] + 2 * t * (1 - t) * b[k] + t * t * c[k]))
/** Courbe douce qui passe par tous les points */
const smooth = (points) =>
  points.slice(1).flatMap((_, i) => {
    const [p0, p1, p2, p3] = [points[Math.max(0, i - 1)], points[i], points[i + 1], points[Math.min(points.length - 1, i + 2)]]
    return curve(
      (t) => [0, 1].map((k) => 0.5 * (2 * p1[k] + (p2[k] - p0[k]) * t + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t * t + (3 * p1[k] - p0[k] - 3 * p2[k] + p3[k]) * t ** 3)),
      12
    )
  })
const box = (x0, y0, x1, y1) => closed([x0, y0], [x1, y0], [x1, y1], [x0, y1])
const wave = [[-4.1, -0.1], [-2.4, 1.3], [0.1, -1.3], [2.3, 0.9], [4.1, -0.6]]

/** nom : [côté de la case en pixels d'interface, épaisseur du trait, traits] */
const ICONS = {
  logo: [16, 2, smooth(wave.map(([x, y]) => [x * 1.35, y * 1.35]))],
  all: [10, 0.95, [box(-3.5, -3.5, -1.2, -1.2), box(1.2, -3.5, 3.5, -1.2), box(-3.5, 1.2, -1.2, 3.5), box(1.2, 1.2, 3.5, 3.5)].flat()],
  info: [10, 0.95, [...circle(0, 0, 3.8), ...line([0, -0.2], [0, 1.8]), [0, -1.75, 0, -1.75]]],
  pvp: [10, 0.95, [...line([-3.4, -3.4], [3.4, 3.4]), ...line([3.4, -3.4], [-3.4, 3.4]), ...line([-3.3, 0.9], [-0.9, 3.3]), ...line([3.3, 0.9], [0.9, 3.3])]],
  render: [10, 0.95, [...quad([-4.2, 0], [0, -5.8], [4.2, 0]), ...quad([-4.2, 0], [0, 5.8], [4.2, 0]), ...circle(0, 0, 1.25)]],
  game: [10, 0.95, [...box(-3.9, -3.2, 3.9, 2.1), ...line([0, 2.1], [0, 3.8]), ...line([-1.8, 3.8], [1.8, 3.8])]],
  packs: [10, 0.95, [...closed([0, -4], [3.5, -2], [3.5, 2], [0, 4], [-3.5, 2], [-3.5, -2]), ...line([-3.5, -2], [0, 0], [3.5, -2]), ...line([0, 0], [0, 4])]],
  general: [10, 0.95, [...line([-3.6, -2], [3.6, -2]), ...line([1.3, -3.1], [1.3, -0.9]), ...line([-3.6, 2], [3.6, 2]), ...line([-1.3, 0.9], [-1.3, 3.1])]],
  search: [10, 0.95, [...circle(-0.5, -0.5, 2.8), ...line([1.6, 1.6], [3.3, 3.3])]],
  close: [10, 0.95, [...line([-2.5, -2.5], [2.5, 2.5]), ...line([2.5, -2.5], [-2.5, 2.5])]],
  back: [10, 0.95, [...line([-3.3, 0], [3.3, 0]), ...line([-0.6, -2.7], [-3.3, 0], [-0.6, 2.7])]],
  previous: [10, 0.95, line([1.3, -2.9], [-1.5, 0], [1.3, 2.9])],
  next: [10, 0.95, line([-1.3, -2.9], [1.5, 0], [-1.3, 2.9])],
  minus: [10, 0.95, line([-3, 0], [3, 0])],
  plus: [10, 0.95, [...line([-3, 0], [3, 0]), ...line([0, -3], [0, 3])]],
  move: [10, 0.95, [...line([-3.7, 0], [3.7, 0]), ...line([0, -3.7], [0, 3.7]), ...line([-1.3, -2.5], [0, -3.7], [1.3, -2.5]), ...line([-1.3, 2.5], [0, 3.7], [1.3, 2.5]), ...line([-2.5, -1.3], [-3.7, 0], [-2.5, 1.3]), ...line([2.5, -1.3], [3.7, 0], [2.5, 1.3])]],
  check: [10, 1.4, line([-2.8, 0.2], [-0.9, 2.2], [2.9, -2])]
}
const icons = []
for (const [name, [side, stroke, strokes]] of Object.entries(ICONS)) {
  const n = side * SCALE
  const at = cell(n, n)
  paint(at, n, n, (x, y) => (strokes.some((s) => seg(x - side / 2, y - side / 2, s) <= stroke / 2) ? 1 : 0))
  icons.push([name, side, at])
}

writeFileSync(join(OUT, 'ui.png'), png(SIZE, SIZE, px))
const META = JSON.stringify({ texture: { blur: true, clamp: true } }, null, 2) + '\n'
writeFileSync(join(OUT, 'ui.png.mcmeta'), META)

// ---------------------------------------------------------------- disposition lue par le mod

const table = (rows) => rows.map(([r, [x, y]]) => `\t\t{${r}f, ${x}, ${y}}`).join(',\n')
writeFileSync(
  JAVA,
  `package fr.alykell.aloria.hud;

/** Place des formes et des icônes dans textures/ui/ui.png. Écrit par scripts/hud-textures.mjs : ne pas modifier à la main. */
public final class UiAtlas {
	static final int SIZE = ${SIZE};
	/** Texels par pixel d'interface */
	static final int SCALE = ${SCALE};
	/** {rayon, x, y} : carré arrondi de côté 2 × rayon + 2 */
	static final float[][] FILL = {
${table(fills)}
	};
	/** Contours de 0,5 px */
	static final float[][] RING_THIN = {
${table(rings[0.5])}
	};
	/** Contours de 1 px */
	static final float[][] RING = {
${table(rings[1])}
	};
	/** Halo d'une pilule de rayon 9, qui déborde de GLOW px */
	static final int GLOW = ${GLOW};
	static final int[] GLOW_AT = {${glowAt.join(', ')}};

	private UiAtlas() {
	}

	/** Icônes : côté de la case (pixels d'interface), x, y */
	public enum Icon {
${icons.map(([name, side, [x, y]]) => `\t\t${name.toUpperCase()}(${side}, ${x}, ${y})`).join(',\n')};

		final int side;
		final int x;
		final int y;

		Icon(int side, int x, int y) {
			this.side = side;
			this.x = x;
			this.y = y;
		}
	}
}
`
)
console.log('ui.png :', shelfY + shelfH, 'lignes utilisées sur', SIZE)

// ---------------------------------------------------------------- fond de plage

const EDGE = ['C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', 'C:/Program Files/Microsoft/Edge/Application/msedge.exe'].find(existsSync)
if (!EDGE) console.log('Edge introuvable : beach.png inchangé')
else {
  const dir = mkdtempSync(join(tmpdir(), 'aloria-beach-'))
  const svg = pathToFileURL(join(root, 'src/renderer/src/assets/beach-night.svg')).href
  // Fenêtre de 600 × 310, en 2x ; coins de 12 px transparents : l'image est découpée en 9 et ses coins gardent leur taille
  writeFileSync(
    join(dir, 'beach.html'),
    `<style>html,body{margin:0;background:transparent}
    #w{position:relative;width:600px;height:310px;overflow:hidden;border-radius:12px}
    img{position:absolute;left:-20px;top:-20px;width:640px;height:350px;object-fit:cover;filter:blur(4px)}
    #v{position:absolute;inset:0;background:linear-gradient(rgba(4,14,26,.62),rgba(4,14,26,.5))}</style>
    <div id=w><img src="${svg}"><div id=v></div></div>`
  )
  const out = join(dir, 'beach.png')
  execFileSync(EDGE, ['--headless=new', '--disable-gpu', '--allow-file-access-from-files', '--default-background-color=00000000', '--force-device-scale-factor=2', '--window-size=600,310', '--hide-scrollbars', '--virtual-time-budget=2000', `--user-data-dir=${join(dir, 'profil')}`, `--screenshot=${out}`, pathToFileURL(join(dir, 'beach.html')).href], { stdio: 'ignore' })
  writeFileSync(join(OUT, 'beach.png'), readFileSync(out))
  writeFileSync(join(OUT, 'beach.png.mcmeta'), META)
  try {
    rmSync(dir, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 })
  } catch {
    // Edge garde parfois un fichier ouvert : dossier temporaire, sans gêne
  }
  console.log('beach.png écrite')
}
